package cn.cordys.crm.agent.client;

import cn.cordys.crm.agent.client.AgentRunClient.RunEvent;
import org.apache.commons.lang3.StringUtils;
import org.springframework.core.ResolvableType;
import org.springframework.core.codec.StringDecoder;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DefaultDataBufferFactory;
import reactor.adapter.JdkFlowAdapter;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import reactor.util.retry.Retry;

import java.io.EOFException;
import java.io.IOException;
import java.net.ConnectException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/** 单个运行的 SSE 读取、解码和续接。每次订阅独立维护游标，重连时重新核验用户密钥。 */
final class AgentRunStream {
    private static final String INTERRUPTED = "对话流中断，请查看原任务状态";
    private final AgentHttpClient transport;
    private final String runId;
    private final String userId;
    private final String orgId;

    AgentRunStream(AgentHttpClient transport, String runId, String userId, String orgId) {
        this.transport = transport;
        this.runId = runId;
        this.userId = userId;
        this.orgId = orgId;
    }

    /**
     * 游标只在完整事件解析后推进。网络中断时仅续读一次原运行。
     */
    Flux<RunEvent> events(long lastSequence) {
        return Flux.defer(() -> {
            AtomicLong cursor = new AtomicLong(lastSequence);
            return Flux.defer(() -> readLines(cursor.get()))
                    .subscribeOn(Schedulers.boundedElastic())
                    // Cockpit 空闲时每 15 秒发送心跳，按行计时，允许长时间等待用户确认。
                    .timeout(Duration.ofMinutes(1))
                    .bufferUntil(String::isEmpty)
                    .filter(lines -> lines.getLast().isEmpty())
                    .mapNotNull(AgentRunStream::parseEvent)
                    .filter(event -> ("reset".equals(event.event()) && event.sequence() == 0)
                            || event.sequence() > cursor.get())
                    .doOnNext(event -> cursor.set(event.sequence()))
                    .concatWith(Flux.error(new EOFException(INTERRUPTED)))
                    .takeUntil(RunEvent::terminal)
                    .retryWhen(Retry.backoff(1, Duration.ofMillis(200))
                            .filter(AgentRunFailure::isRetryableStreamFailure)
                            .onRetryExhaustedThrow((spec, signal) -> {
                                // 复用连接异常路径，避免把未取得终态的运行记为已保存的失败回答。
                                return new ConnectException(INTERRUPTED).initCause(signal.failure());
                            }))
                    // 后台交互和历史处理可能同步访问 CRM，不能占用 HTTP 回调线程。
                    .publishOn(Schedulers.boundedElastic(), true, 1);
        });
    }

    /**
     * 凭证查询仍在阻塞线程执行。直接订阅 JDK 响应体，取消或超时会向上游传递并关闭旧连接。
     */
    private Flux<String> readLines(long lastSequence) {
        HttpRequest.Builder builder;
        try {
            builder = transport.streamBuilder(AgentRunClient.runPath(runId) + "/events", userId, orgId)
                    .header("Accept", "text/event-stream")
                    .header("X-Event-Epoch", runId)
                    .GET();
        } catch (IOException e) {
            return Flux.error(e);
        }
        if (lastSequence > 0) {
            builder.header("Last-Event-ID", Long.toString(lastSequence));
        }
        var responseFuture = transport.httpClient.sendAsync(builder.build(), HttpResponse.BodyHandlers.ofPublisher());
        return Mono.fromFuture(responseFuture)
                .flatMapMany(response -> {
                    Flux<DataBuffer> body = JdkFlowAdapter.flowPublisherToFlux(response.body())
                            .flatMapIterable(buffers -> buffers, 1)
                            .map(DefaultDataBufferFactory.sharedInstance::wrap);
                    StringDecoder decoder = StringDecoder.textPlainOnly();
                    ResolvableType text = ResolvableType.forClass(String.class);
                    if (response.statusCode() / 100 != 2) {
                        return decoder.decodeToMono(body, text, null, Map.of())
                                .onErrorReturn("")
                                .defaultIfEmpty("")
                                .flatMapMany(message -> Flux.error(
                                        transport.statusException(response.statusCode(), message)));
                    }
                    // 沿用原有长回答能力，避免默认的 256 KiB 行限制截断终态正文。
                    decoder.setMaxInMemorySize(-1);
                    return decoder.decode(body, text, null, Map.of());
                });
    }

    private static RunEvent parseEvent(List<String> lines) {
        String eventId = null;
        String event = null;
        StringBuilder data = new StringBuilder();
        for (String line : lines) {
            if (line.startsWith("id:")) {
                eventId = line.substring(3).trim();
            } else if (line.startsWith("event:")) {
                event = line.substring(6).trim();
            } else if (line.startsWith("data:")) {
                if (!data.isEmpty()) {
                    data.append('\n');
                }
                data.append(line.substring(5).stripLeading());
            }
        }
        if (event == null) {
            return null;
        }
        long sequence = StringUtils.isNumeric(eventId) ? Long.parseLong(eventId) : 0;
        return new RunEvent(sequence, event, data.toString());
    }
}
