package cn.cordys.crm.agent.client;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * JDK 21 的请求超时无法约束收到响应头后停滞的响应体。同步调用等待整个响应，并在超时或中断时取消传输。
 * SSE 由流订阅独立按行计时，不走此路径。
 */
final class AgentHttpExchange {
    private AgentHttpExchange() {
    }

    static HttpResponse<String> send(HttpClient client, HttpRequest request) throws IOException, InterruptedException {
        Duration timeout = request.timeout().orElse(AgentHttpClient.LOOKUP_TIMEOUT);
        var pending = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        try {
            return pending.get(timeout.toNanos(), TimeUnit.NANOSECONDS);
        } catch (TimeoutException timeoutError) {
            HttpTimeoutException failure = new HttpTimeoutException("Agent 请求超时");
            failure.initCause(timeoutError);
            throw failure;
        } catch (ExecutionException failure) {
            if (failure.getCause() instanceof IOException io) {
                throw io;
            }
            throw new IOException("Agent 请求失败", failure.getCause());
        } finally {
            if (!pending.isDone()) {
                pending.cancel(true);
            }
        }
    }
}
