package cn.cordys.crm.agent.chat;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.client.AgentRunClient;
import cn.cordys.crm.agent.client.AgentRunResult;
import cn.cordys.crm.agent.dto.ModelTokenUsage;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.codec.ServerSentEvent;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 每次订阅独立维护事件进度，校验运行归属并转换为前端 SSE。
 */
final class AgentChatEventAdapter {

    static final String INVALID_REPLAY = "请求与对话不匹配，无法恢复";
    private static final int PREVIEW_LIMIT = 4096;
    private static final String CONVERSATION_ID = "conversationId";
    private static final String RUN_ID = "runId";
    private static final String ERROR = "error";
    private final AgentActionService actions;
    private final AgentChatProgress progress;
    private final boolean previewEnabled;
    private final Long dispatchVersion;
    private final ChatRecordCollector collector;
    private final String userId;
    private final String orgId;

    AgentChatEventAdapter(
            AgentActionService actions,
            boolean progressEnabled,
            boolean previewEnabled,
            ChatRecordCollector collector,
            String userId,
            String orgId,
            Long dispatchVersion) {
        this.actions = actions;
        this.dispatchVersion = dispatchVersion;
        this.progress = new AgentChatProgress(progressEnabled, collector);
        this.previewEnabled = previewEnabled && dispatchVersion != null;
        this.collector = collector;
        this.userId = userId;
        this.orgId = orgId;
    }

    static ServerSentEvent<String> sse(String event, String data, String eventId) {
        ServerSentEvent.Builder<String> builder = ServerSentEvent.<String>builder()
                .event(event)
                .data(data);
        if (eventId != null) {
            builder.id(eventId);
        }
        return builder.build();
    }

    static ServerSentEvent<String> stopped() {
        return sse(ERROR, JSON.toJSONString(Map.of(
                "code", "STOPPED", ERROR, AgentChatEventPayload.MANUAL_STOP_MESSAGE)), null);
    }

    static ServerSentEvent<String> rejected(String message) {
        return sse(ERROR, JSON.toJSONString(Map.of("code", "REQUEST_REJECTED",
                ERROR, StringUtils.defaultIfBlank(message, "请求未受理"))), null);
    }

    static ServerSentEvent<String> runFrame(String conversationId, String runId, String eventId) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put(CONVERSATION_ID, conversationId);
        payload.put(RUN_ID, runId);
        payload.put("userMessageId", runId + ":user");
        payload.put("assistantMessageId", runId + ":assistant");
        return sse("run", JSON.toJSONString(payload), eventId);
    }

    List<ServerSentEvent<String>> adapt(AgentRunClient.RunEvent event) {
        Map<String, Object> data = AgentRunResult.eventData(event.data());
        verifyDispatch(data);
        String eventId = event.sequence() > 0 ? Long.toString(event.sequence()) : null;
        return switch (event.event()) {
            case "run.started" -> List.of(runStarted(data, eventId));
            case "reset" -> List.of(reset(data));
            case "interaction.required" -> interaction(data, eventId);
            case "answer.preview" -> preview(data, eventId);
            case "run.completed" -> completed(data, eventId);
            case "run.failed" -> List.of(failed(data, eventId, false));
            case "run.cancelled" -> List.of(failed(data, eventId, true));
            default -> progressFrame(progress.step(event, data), eventId);
        };
    }

    private List<ServerSentEvent<String>> progressFrame(Map<String, Object> step, String eventId) {
        if (step.isEmpty()) {
            return List.of();
        }
        String json = JSON.toJSONString(step);
        collector.appendFrame(json);
        return List.of(sse("progress", json, eventId));
    }

    private void verifyDispatch(Map<String, Object> data) {
        if (dispatchVersion != null && (!matchesRun(data)
                || !(data.get("dispatchVersion") instanceof Number version)
                || !dispatchVersion.toString().equals(version.toString()))) {
            throw new GenericException(INVALID_REPLAY);
        }
    }

    private ServerSentEvent<String> reset(Map<String, Object> data) {
        if (!matchesRun(data) || !collector.getRunId().equals(data.get("eventEpoch"))) {
            throw new GenericException(INVALID_REPLAY);
        }
        progress.reset();
        collector.resetDisplayFrames();
        return sse("reset", JSON.toJSONString(Map.of(RUN_ID, collector.getRunId(),
                CONVERSATION_ID, collector.getConversationId(), "requestId", collector.getRequestId())), null);
    }

    private ServerSentEvent<String> runStarted(Map<String, Object> data, String eventId) {
        String runId = AgentChatEventPayload.string(data.get(RUN_ID));
        ServerSentEvent<String> frame = runFrame(collector.getConversationId(), runId, eventId);
        collector.recordStart(data.get("occurredAt"));
        collector.appendFrame(frame.data());
        return frame;
    }

    private List<ServerSentEvent<String>> interaction(Map<String, Object> data, String eventId) {
        Map<?, ?> current = data.get("interaction") instanceof Map<?, ?> value ? value : Map.of();
        if (current.containsKey("writeId") && !actions.visible(current, collector.getRunId(), userId, orgId)) {
            return List.of();
        }
        Map<String, Object> payload = AgentChatEventPayload.interactionData(current);
        payload.put(CONVERSATION_ID, collector.getConversationId());
        payload.put("orgId", orgId);
        payload.put("userId", userId);
        payload.put("createdAt", System.currentTimeMillis());
        // 已知创建字段只供当前用户在追问弹窗中核对，不交给历史和日志收集器。
        return List.of(sse("confirm", JSON.toJSONString(payload), eventId));
    }

    /**
     * 仅转发已绑定运行的可替换快照。空串清除预览，非法快照直接丢弃，不拼接或写入历史、用量与执行日志。
     */
    private List<ServerSentEvent<String>> preview(Map<String, Object> data, String eventId) {
        if (!previewEnabled || eventId == null || !(data.get("text") instanceof String text)
                || text.length() > PREVIEW_LIMIT
                || text.codePoints().anyMatch(cp -> Character.getType(cp) == Character.SURROGATE)) {
            return List.of();
        }
        return List.of(sse("preview", JSON.toJSONString(Map.of("text", text)), eventId));
    }

    List<ServerSentEvent<String>> completed(Map<String, Object> data, String eventId) {
        if (!(data.get("output") instanceof Map<?, ?> output) || !(output.get("text") instanceof String answer)) {
            throw new GenericException("Agent 运行结果缺少答复正文");
        }
        collector.setResponse(data);
        ModelTokenUsage usage = AgentRunResult.modelTokenUsage(data, true);
        collector.collectUsage(usage);
        String runId = AgentChatEventPayload.string(data.get(RUN_ID));
        Map<String, Object> done = new LinkedHashMap<>();
        done.put(CONVERSATION_ID, collector.getConversationId());
        done.put(RUN_ID, runId);
        done.put("assistantMessageId", runId + ":assistant");
        done.put("state", "SUCCESS");
        done.putAll(collector.completeAnswer(output, answer));
        if (usage != null) {
            long totalTokens = usage.getInputTokens() + usage.getOutputTokens();
            done.put("usage", Map.of(
                    "inputTokens", usage.getInputTokens(),
                    "outputTokens", usage.getOutputTokens(),
                    "totalTokens", totalTokens));
            done.put("totalTokens", totalTokens);
        }
        return List.of(sse("chunk", answer, null), sse("done", JSON.toJSONString(done), eventId));
    }

    ServerSentEvent<String> failed(Map<String, Object> data, String eventId, boolean cancelled) {
        collector.setResponse(data);
        Map<?, ?> error = data.get(ERROR) instanceof Map<?, ?> value ? value : Map.of();
        String message = cancelled ? AgentChatEventPayload.cancelledMessage(error)
                : StringUtils.defaultIfBlank(AgentChatEventPayload.string(error.get("message")), "对话服务不可用");
        collector.collectUsage(AgentRunResult.modelTokenUsage(data, false));
        collector.completeFailure(message, cancelled);
        if (!cancelled) {
            String json = JSON.toJSONString(Map.of(
                    RUN_ID, AgentChatEventPayload.string(data.get(RUN_ID)),
                    ERROR, message));
            return sse(ERROR, json, eventId);
        }
        String json = JSON.toJSONString(Map.of(
                "code", "STOPPED",
                "status", "stopped",
                ERROR, message,
                "message", message));
        return sse(ERROR, json, collector.getConversationId());
    }

    private boolean matchesRun(Map<String, Object> data) {
        return collector.getRunId().equals(data.get(RUN_ID))
                && collector.getConversationId().equals(data.get(CONVERSATION_ID))
                && collector.getRequestId().equals(data.get("requestId"));
    }

}
