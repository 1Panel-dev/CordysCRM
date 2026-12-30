package cn.cordys.crm.agent.chat;

import org.apache.commons.lang3.StringUtils;

import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 单次对话的执行摘要。只保留结束工具的名称、状态、用时及终态公开字段。
 */
final class AgentChatTrace {
    private static final int MAX_TRACE_TOOLS = 20;
    private static final int MAX_TRACE_BYTES = 1 << 20;
    private static final String ERROR = "error";
    private final List<Map<String, Object>> tools = new ArrayList<>();
    private final Map<String, Object> terminal = new LinkedHashMap<>();
    private int toolCount;
    private int toolIssueCount;
    private Instant finishedAt;
    private boolean hasResponse;

    void recordTool(Map<String, Object> step) {
        String status = step.get("status") instanceof String value ? value : "ENDED";
        if (!"SUCCESS".equals(status) && !"ENDED".equals(status)) {
            toolIssueCount++;
        }
        toolCount++;
        if (toolCount > MAX_TRACE_TOOLS) {
            return;
        }
        Map<String, Object> tool = new LinkedHashMap<>();
        if (step.get("actionTitle") instanceof String name) {
            putSummary(tool, "name", name, 80);
        }
        tool.put("status", status);
        if (step.get("durationMs") instanceof Number duration) {
            tool.put("durationMs", duration.longValue());
        }
        tools.add(Map.copyOf(tool));
    }

    void recordResponse(Map<String, Object> response) {
        terminal.clear();
        hasResponse = !response.isEmpty();
        // SSE 使用事件时间，断流补查和定时归档使用同一运行的完成时间。
        finishedAt = eventTime(response.get("occurredAt"));
        if (finishedAt == null) {
            finishedAt = eventTime(response.get("finishedAt"));
        }
        if (response.get("output") instanceof Map<?, ?> output && output.get("text") instanceof String answer) {
            putSummary(terminal, "answer", answer, MAX_TRACE_BYTES);
        }
        if (response.get(ERROR) instanceof Map<?, ?> error) {
            recordFailure(error.get("code") instanceof String code ? code : null,
                    error.get("message") instanceof String message ? message : null);
        }
    }

    void recordFailure(String code, String message) {
        if (!terminal.containsKey("errorCode")) {
            putSummary(terminal, "errorCode", code, 128);
        }
        if (!terminal.containsKey(ERROR)) {
            putSummary(terminal, ERROR, message, 1000);
        }
    }

    Map<String, Object> snapshot(String modelId, Instant startedAt, boolean interrupted) {
        Map<String, Object> fields = new LinkedHashMap<>(terminal);
        putSummary(fields, "modelId", modelId, 128);
        if (startedAt != null && finishedAt != null && !finishedAt.isBefore(startedAt)) {
            fields.put("durationMs", Duration.between(startedAt, finishedAt).toMillis());
        }
        if (toolCount > 0) {
            fields.put("toolCount", toolCount);
            fields.put("tools", List.copyOf(tools));
            if (toolIssueCount > 0) {
                fields.put("toolIssueCount", toolIssueCount);
            }
        }
        if (interrupted && !hasResponse) {
            fields.put("errorCode", "STREAM_ENDED");
            fields.put(ERROR, "对话流在返回最终结果前中断");
        }
        return Map.copyOf(fields);
    }

    boolean hasToolIssues() {
        return toolIssueCount > 0;
    }

    static Instant eventTime(Object occurredAt) {
        if (occurredAt instanceof String text) {
            try {
                return Instant.parse(text);
            } catch (DateTimeParseException ignored) {
                return null;
            }
        }
        return null;
    }

    /**
     * 按 Unicode 码点截断并标记，不切断代理对。
     */
    private static void putSummary(Map<String, Object> trace, String key, String text, int limit) {
        if (StringUtils.isBlank(text)) {
            return;
        }
        if (text.length() <= limit) {
            trace.put(key, text);
            return;
        }
        int length = text.codePointCount(0, text.length());
        trace.put(key, length > limit ? text.substring(0, text.offsetByCodePoints(0, limit)) : text);
        if (length > limit) {
            trace.put(key + "Truncated", true);
            trace.put(key + "Length", length);
        }
    }
}
