package cn.cordys.crm.agent.client;

import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.client.AgentRunClient.RunEvent;
import cn.cordys.crm.agent.client.AgentRunClient.RunStatus;
import cn.cordys.crm.agent.dto.AgentChatResponse;
import cn.cordys.crm.agent.dto.AgentRunCreateRequest;
import cn.cordys.crm.agent.dto.ModelTokenUsage;
import org.apache.commons.lang3.StringUtils;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 统一解释终态数据。断流后的快照必须属于原始请求，不能伪造续读游标。 */
public final class AgentRunResult {
    private AgentRunResult() {
    }

    public static Map<String, Object> eventData(String data) {
        Map<String, Object> parsed = JSON.parseToMap(data);
        return parsed == null ? Map.of() : parsed;
    }

    static AgentChatResponse response(RunEvent terminal, RunStatus created, AgentRunCreateRequest.Model model)
            throws IOException {
        Map<String, Object> data = eventData(terminal.data());
        if (!"run.completed".equals(terminal.event())) {
            throw new IOException(errorMessage(data, "Agent 运行未完成"));
        }
        String answer = answerText(data);
        if (answer == null) {
            throw new IOException("Agent 运行结果缺少答复正文");
        }
        AgentChatResponse response = new AgentChatResponse(answer, created.getConversationId(), created.getRunId());
        response.setUsage(modelTokenUsage(data, true));
        response.setModelId(model == null ? null : model.getId());
        return response;
    }

    static List<RunEvent> restore(Map<?, ?> snapshot, String runId, String conversationId, String requestId,
            boolean started) {
        if (!matches(snapshot, runId, conversationId, requestId)) {
            return List.of();
        }
        String status = String.valueOf(snapshot.get("status"));
        if (!validTerminal(snapshot, status)) {
            return List.of();
        }
        RunEvent terminal = new RunEvent(0, "run." + status, JSON.toJSONString(snapshot));
        if (started) {
            return List.of(terminal);
        }
        Map<String, Object> start = new LinkedHashMap<>();
        start.put("runId", runId);
        if (snapshot.containsKey("dispatchVersion")) {
            start.put("dispatchVersion", snapshot.get("dispatchVersion"));
            start.put("conversationId", conversationId);
            start.put("requestId", requestId);
        }
        start.put("occurredAt", snapshot.get("createdAt"));
        return List.of(new RunEvent(0, "run.started", JSON.toJSONString(start)), terminal);
    }

    private static boolean matches(Map<?, ?> snapshot, String runId, String conversationId, String requestId) {
        return snapshot != null && !StringUtils.isAnyBlank(runId, conversationId, requestId)
                && runId.equals(snapshot.get("runId"))
                && conversationId.equals(snapshot.get("conversationId"))
                && requestId.equals(snapshot.get("requestId"));
    }

    /** 流式补查与定时归档遵循同一终态契约，禁止用不完整的错误信息结束本次请求。 */
    public static boolean validTerminal(Map<?, ?> snapshot, String status) {
        return switch (status) {
            case "completed" -> answerText(snapshot) != null;
            case "failed" -> validError(snapshot.get("error"), "RUN_FAILED");
            case "cancelled" -> validError(snapshot.get("error"), "RUN_CANCELLED");
            default -> false;
        };
    }

    private static boolean validError(Object value, String code) {
        return value instanceof Map<?, ?> error && code.equals(error.get("code"))
                && error.get("message") instanceof String;
    }

    private static String answerText(Map<?, ?> data) {
        return data.get("output") instanceof Map<?, ?> output && output.get("text") instanceof String text
                ? text : null;
    }

    /**
     * 终态同时上报模型请求次数、失败次数和累计耗时。旧版仅有 Token 用量时沿用原有计量口径。
     */
    public static ModelTokenUsage modelTokenUsage(Map<String, Object> data, boolean successful) {
        if (!(data.get("usage") instanceof Map<?, ?> usage)) {
            return null;
        }
        boolean measured = usage.get("callCount") instanceof Number
                && usage.get("failureCount") instanceof Number && usage.get("totalLatencyMs") instanceof Number;
        long calls = measured ? nonNegativeLong(usage.get("callCount")) : 1L;
        long failures = measured ? Math.min(calls, nonNegativeLong(usage.get("failureCount")))
                : successful ? 0L : 1L;
        return ModelTokenUsage.builder()
                .inputTokens(nonNegativeLong(usage.get("inputTokens")))
                .outputTokens(nonNegativeLong(usage.get("outputTokens")))
                .callCount(calls)
                .successCount(calls - failures)
                .failureCount(failures)
                .fallbackCount(0L)
                .totalLatencyMs(measured ? nonNegativeLong(usage.get("totalLatencyMs")) : 0L)
                .build();
    }

    private static long nonNegativeLong(Object value) {
        return value instanceof Number number ? Math.max(0L, number.longValue()) : 0L;
    }

    private static String errorMessage(Map<String, Object> data, String fallback) {
        Object error = data.get("error");
        if (error instanceof Map<?, ?> map && map.get("message") != null) {
            return map.get("message").toString();
        }
        return fallback;
    }
}
