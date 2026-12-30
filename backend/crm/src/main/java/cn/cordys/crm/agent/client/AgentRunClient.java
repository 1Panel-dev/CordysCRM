package cn.cordys.crm.agent.client;

import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.domain.AgentWriteAction;
import cn.cordys.crm.agent.dto.AgentChatResponse;
import cn.cordys.crm.agent.dto.AgentConfirmRequest;
import cn.cordys.crm.agent.dto.AgentConfirmResponse;
import cn.cordys.crm.agent.dto.AgentRunCreateRequest;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.io.IOException;
import java.net.ConnectException;
import java.net.http.HttpRequest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * CRM 到 Agent v1 HTTP 契约的适配器。
 */
@Slf4j
@Component
public class AgentRunClient extends AgentHttpClient {
    private static final String RUNS = "/api/v1/runs";
    private static final String BY_REQUEST = RUNS + "/by-request/";

    static String runPath(String runId) {
        return RUNS + "/" + path(runId);
    }

    public AgentChatResponse callSync(AgentRunCreateRequest request, String userId, String orgId)
            throws IOException, InterruptedException {
        RunStatus created = createInteractiveRun(request, userId, orgId);
        RunEvent terminal = streamCreatedRun(created.getRunId(), request.getConversationId(),
                request.getRequestId(), userId, orgId)
                .filter(event -> event.terminal() || "interaction.required".equals(event.event()))
                .next()
                .block();
        if (terminal == null) {
            throw new IOException("Agent event stream ended before terminal event");
        }
        if ("interaction.required".equals(terminal.event())) {
            cancelRun(created.getRunId(), userId, orgId);
            throw new IOException("该请求需要交互确认，请使用流式对话接口");
        }
        return AgentRunResult.response(terminal, created, request.getModel());
    }

    /**
     * 仅限本人主动发起的新请求。currentUser 由控制器认证后传入，流式分发时已切换至后台线程。
     */
    public RunStatus createInteractiveRun(AgentRunCreateRequest request, String currentUser, String orgId)
            throws IOException, InterruptedException {
        return createRun(request, currentUser, orgId, true);
    }

    /**
     * 定时和事件任务只能使用任务执行人已有的有效密钥。
     */
    public RunStatus createBackgroundRun(AgentRunCreateRequest request, String userId, String orgId)
            throws IOException, InterruptedException {
        return createRun(request, userId, orgId, false);
    }

    private RunStatus createRun(AgentRunCreateRequest request, String userId, String orgId, boolean createIfAbsent)
            throws IOException, InterruptedException {
        if (log.isInfoEnabled()) {
            log.info("[agent-chat] create run conversationId={} requestId={}",
                    request.getConversationId(), request.getRequestId());
        }
        long started = System.nanoTime();
        HttpRequest httpRequest;
        try {
            httpRequest = prepareRunRequest(request, userId, orgId, createIfAbsent);
        } catch (RuntimeException e) {
            throw new RequestPreparationException(e);
        }
        long sent = System.nanoTime();
        RunStatus created = execute(httpRequest, RunStatus.class);
        if (log.isInfoEnabled()) {
            log.info("[agent-chat] created runId={} prepareHttpMs={} cockpitMs={}", created.getRunId(),
                    TimeUnit.NANOSECONDS.toMillis(sent - started),
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - sent));
        }
        return created;
    }

    private HttpRequest prepareRunRequest(AgentRunCreateRequest request, String userId, String orgId,
            boolean createIfAbsent) throws IOException {
        HttpRequest.Builder builder = postJsonBuilder(RUNS, request, userId, orgId, createIfAbsent);
        AgentRunCreateRequest.Model model = request.getModel();
        if (model != null && StringUtils.isNotBlank(model.getApiKey())) {
            builder.header("X-Model-Api-Key", model.getApiKey());
        }
        if (StringUtils.isNotBlank(request.getDispatchToken())) {
            builder.header("X-Agent-Dispatch-Token", request.getDispatchToken());
        }
        return builder.build();
    }

    /**
     * 仅原始订阅持有完整输入。续读也中断时只查一次原任务，绝不重发创建、工具或交互请求。
     */
    public Flux<RunEvent> streamCreatedRun(String runId, String conversationId, String requestId, String userId,
            String orgId) {
        return Flux.defer(() -> {
            var started = new AtomicBoolean();
            return streamRunEvents(runId, 0, userId, orgId)
                    .doOnNext(event -> {
                        if ("run.started".equals(event.event())) {
                            started.set(true);
                        } else if ("reset".equals(event.event())) {
                            // 重置会清空已展示的首帧。若补发首帧前再次断流，终态快照也要恢复首帧。
                            started.set(false);
                        }
                    })
                    .onErrorResume(ConnectException.class, failure -> Mono.fromCallable(
                                    () -> terminalSnapshot(runId, conversationId, requestId,
                                            started.get(), userId, orgId))
                            .subscribeOn(Schedulers.boundedElastic())
                            .onErrorReturn(List.of())
                            .flatMapMany(Flux::fromIterable)
                            .switchIfEmpty(Flux.error(failure)));
        });
    }

    private List<RunEvent> terminalSnapshot(String runId, String conversationId, String requestId, boolean started,
            String userId, String orgId) throws IOException, InterruptedException {
        var request = streamBuilder(runPath(runId), userId, orgId)
                .timeout(LOOKUP_TIMEOUT).header("Accept", "application/json").GET().build();
        Map<?, ?> snapshot = execute(request, Map.class);
        return AgentRunResult.restore(snapshot, runId, conversationId, requestId, started);
    }

    public Flux<RunEvent> streamRunEvents(String runId, long lastSequence, String userId, String orgId) {
        return new AgentRunStream(this, runId, userId, orgId).events(lastSequence);
    }

    /**
     * 只读查询原运行。即使远端只返回响应头后一直挂起，补查也应在限时内退出。
     */
    public Map<String, Object> readArchiveSnapshot(String runId, String requestId, String userId, String orgId)
            throws IOException, InterruptedException {
        String location = runId == null ? BY_REQUEST + path(requestId) : runPath(runId);
        HttpRequest request = archiveQuery(location, userId, orgId);
        return AgentRunResult.eventData(internalCall(request));
    }

    /**
     * 复用只读补查的身份核验和超时，后台投递不能为用户新建密钥。
     */
    public void sendDecision(AgentWriteAction action) throws IOException, InterruptedException {
        var query = archiveQuery("/api/v1/interactions/" + path(action.interactionId()) + "/response",
                action.userId(), action.organizationId());
        String body = JSON.toJSONString(Map.of("status", action.decision().toLowerCase(Locale.ROOT),
                "answers", Map.of(), "writeId", action.writeId(), "previewVersion", action.previewVersion()));
        var receipt = internalCall(HttpRequest.newBuilder(query, (name, value) -> true)
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build());
        parseJson(receipt, InteractionReceipt.class).requireAcceptance(action.interactionId());
    }

    public RunStatus findRunByRequest(String requestId, String userId, String orgId)
            throws IOException, InterruptedException {
        return execute(baseBuilder(BY_REQUEST + path(requestId), userId, orgId)
                .header("Accept", "application/json").GET().build(), RunStatus.class);
    }

    public void cancelRun(String runId, String userId, String orgId) throws IOException, InterruptedException {
        log.info("[agent-chat] cancel runId={}", runId);
        execute(deleteBuilder(runPath(runId), userId, orgId).build(), null);
    }

    public void cancelRunByRequest(String requestId, String userId, String orgId)
            throws IOException, InterruptedException {
        var request = deleteBuilder(BY_REQUEST + path(requestId), userId, orgId).build();
        var receipt = execute(request, CancellationReceipt.class);
        if (!requestId.equals(receipt.requestId())) {
            throw new IOException("取消回执与请求不匹配");
        }
    }

    public AgentConfirmResponse respondToInteraction(
            String interactionId, AgentConfirmRequest request, String userId, String orgId) {
        log.info("[agent-chat] answer interactionId={}", interactionId);
        try {
            Map<String, Object> response = new LinkedHashMap<>();
            AgentConfirmRequest.Outcome outcome = request.getOutcome();
            response.put("status", outcome.name().toLowerCase(Locale.ROOT));
            response.put("answers", request.getAnswers());
            var receipt = execute(postJsonBuilder("/api/v1/interactions/" + path(interactionId) + "/response",
                    response, userId, orgId, false).build(), InteractionReceipt.class);
            receipt.requireAcceptance(interactionId);
            return AgentConfirmResponse.builder().success(true).dialogId(interactionId).build();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return interactionFailure(interactionId, interrupted);
        } catch (IOException | RuntimeException failure) {
            return interactionFailure(interactionId, failure);
        }
    }

    private AgentConfirmResponse interactionFailure(String interactionId, Exception failure) {
        if (AgentRunFailure.isExpiredInteraction(failure)) {
            return AgentConfirmResponse.expired(interactionId);
        }
        if (log.isWarnEnabled()) {
            log.warn("[agent-chat] interaction failed: interactionId={} type={}", interactionId,
                    failure.getClass().getSimpleName());
        }
        return AgentConfirmResponse.builder().success(false).dialogId(interactionId)
                .errorMessage(AgentRunFailure.friendlyMessage(failure, "确认提交失败，请稍后重试")).build();
    }

    public void submitFeedback(String runId, boolean helpful, String reason, String userId, String orgId)
            throws IOException, InterruptedException {
        Map<String, Object> feedback = new LinkedHashMap<>();
        feedback.put("helpful", helpful);
        feedback.put("reason", reason);
        execute(putJsonBuilder(runPath(runId) + "/feedback", feedback, userId, orgId).build(), null);
    }

    private record InteractionReceipt(String interactionId, boolean accepted) {
        void requireAcceptance(String expectedId) throws IOException {
            if (!accepted || !expectedId.equals(interactionId)) {
                throw new IOException("交互回执未确认本次回复");
            }
        }
    }

    public record RunEvent(long sequence, String event, String data) {
        public boolean terminal() {
            return "run.completed".equals(event) || "run.failed".equals(event) || "run.cancelled".equals(event);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record CancellationReceipt(String requestId) {
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class RunStatus {
        private Long dispatchVersion;
        private String runId;
        private String conversationId;
        private String requestId;
        private String status;
    }
}
