package cn.cordys.crm.agent.chat;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 仅投影前端展示所需的交互、进度与取消字段，禁止直接转发工具请求和结果。
 */
final class AgentChatEventPayload {

    static final String MANUAL_STOP_MESSAGE = "对话已被手动停止";
    private static final String TITLE = "title";
    private static final int SUMMARY_LIMIT = 240;
    private static final Pattern UNSAFE_CHAR = Pattern.compile("[\\p{Cc}\\p{Cf}\\p{Cs}\\p{Zl}\\p{Zp}]");

    private AgentChatEventPayload() {
    }

    static String string(Object value) {
        return value == null ? "" : value.toString();
    }

    static Map<String, Object> interactionData(Map<?, ?> interaction) {
        String type = string(interaction.get("type"));
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("dialogId", string(interaction.get("interactionId")));
        boolean confirmation = "confirmation".equals(type);
        payload.put("confirmation", confirmation);
        if (confirmation) {
            if (interaction.containsKey("writeId")) {
                payload.put("writeId", interaction.get("writeId"));
                payload.put("previewVersion", interaction.get("previewVersion"));
                payload.put("expiresAt", interaction.get("expiresAt"));
            }
            payload.put("items", List.of(Map.of("prompt", string(interaction.get("description")),
                    TITLE, string(interaction.get(TITLE)), "selectionType", "SINGLE", "options", List.of())));
            return payload;
        }
        List<Map<String, Object>> items = new ArrayList<>();
        payload.put("items", items);
        if (!(interaction.get("questions") instanceof List<?> questions)) {
            return payload;
        }
        if ("questions".equals(type)) {
            addQuestionContext(payload, interaction);
        }
        for (Object raw : questions) {
            if (raw instanceof Map<?, ?> question) {
                items.add(questionItem(question));
            }
        }
        return payload;
    }

    private static void addQuestionContext(Map<String, Object> payload, Map<?, ?> interaction) {
        if (interaction.get("module") instanceof String module && !module.isBlank()
                && !UNSAFE_CHAR.matcher(module).find()) {
            payload.put("module", module);
        }
        if (interaction.get("values") instanceof Map<?, ?> values) {
            payload.put("values", values);
        }
    }

    private static Map<String, Object> questionItem(Map<?, ?> question) {
        List<?> options = question.get("options") instanceof List<?> values ? values : List.of();
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("prompt", string(question.get("field")));
        item.put(TITLE, string(question.get("label")));
        item.put("selectionType", Boolean.TRUE.equals(question.get("multiple")) ? "MULTIPLE" : "SINGLE");
        item.put("options", options.stream().map(AgentChatEventPayload::string)
                .map(label -> Map.of("label", label, "description", "", "value", label))
                .toList());
        item.put("textInput", options.isEmpty());
        if (question.get("hint") instanceof String hint && !hint.isBlank()) {
            item.put("hint", hint);
        }
        return item;
    }

    static String cancelledMessage(Map<?, ?> error) {
        // 仅透传取消协议的公开文案，其中可能包含停止前已提交的操作及核验结果。
        return "RUN_CANCELLED".equals(error.get("code")) && error.get("message") instanceof String message
                && !message.isBlank() ? message : MANUAL_STOP_MESSAGE;
    }

    private static String progressTimestamp(Object occurredAt) {
        if (occurredAt instanceof String timestamp) {
            try {
                return Instant.parse(timestamp).toString();
            } catch (DateTimeParseException ignored) {
                // 旧事件缺失有效时间时沿用接收时间，不能阻断后续事件。
            }
        }
        return Instant.now().toString();
    }

    static Map<String, Object> reasoningProgressData(Map<String, Object> data, long sequence, boolean completed) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("schemaVersion", 2);
        payload.put("sequence", sequence);
        payload.put("actionId", "reasoning-" + string(data.get("runId")));
        payload.put("stage", "thinking");
        payload.put("status", completed ? "SUCCESS" : "RUNNING");
        payload.put(TITLE, completed ? "已完成思考" : "正在思考");
        payload.put("timestamp", progressTimestamp(data.get("occurredAt")));
        return payload;
    }

    static Map<String, Object> toolProgressData(
            Map<String, Object> data, String actionId, long sequence, boolean completed) {
        ToolStatus state = ToolStatus.from(data.get("status"), completed);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("schemaVersion", 2);
        payload.put("sequence", sequence);
        payload.put("actionId", actionId);
        payload.put("stage", "executing");
        payload.put("status", state.name());
        String actionTitle = progressToolTitle(data);
        payload.put("actionTitle", actionTitle);
        payload.put(TITLE, state.label + "：" + actionTitle);
        payload.put("timestamp", progressTimestamp(data.get("occurredAt")));
        state.appendDetails(payload, data);
        return payload;
    }

    /** 旧事件未提供明确结果时只能显示已结束。开始帧只允许显示输入摘要。 */
    private enum ToolStatus {
        RUNNING("正在处理"),
        SUCCESS("已完成"),
        FAILED("执行失败"),
        CANCELLED("已取消"),
        PENDING("待核验"),
        UNKNOWN("提交结果不明"),
        PARTIAL("部分完成"),
        ENDED("已结束");

        private static final Map<String, ToolStatus> TERMINAL = Map.of(
                "succeeded", SUCCESS,
                "failed", FAILED,
                "cancelled", CANCELLED,
                "pending", PENDING,
                "unknown", UNKNOWN,
                "partial", PARTIAL);
        private final String label;

        ToolStatus(String label) {
            this.label = label;
        }

        private static ToolStatus from(Object status, boolean completed) {
            if (!completed) {
                return RUNNING;
            }
            return status instanceof String value ? TERMINAL.getOrDefault(value, ENDED) : ENDED;
        }

        private void appendDetails(Map<String, Object> payload, Map<String, Object> data) {
            // 完成事件可以单独回放，时长和摘要只采用本次事件的公开字段。
            Map<String, String> details = new LinkedHashMap<>();
            putProgressSummary(details, "input", data.get("inputSummary"));
            if (this != RUNNING) {
                if (data.get("durationMs") instanceof Number duration
                        && (duration instanceof Integer || duration instanceof Long) && duration.longValue() >= 0) {
                    payload.put("durationMs", duration.longValue());
                }
                putProgressSummary(details, "output", data.get("outputSummary"));
            }
            if (!details.isEmpty()) {
                payload.put("details", details);
                payload.put("description", details.getOrDefault("output", details.get("input")));
            }
        }

        private static void putProgressSummary(Map<String, String> details, String key, Object raw) {
            if (!(raw instanceof String value) || UNSAFE_CHAR.matcher(value).find()) {
                return;
            }
            String text = value.strip();
            // 与 Agent 的 UTF-16 长度限制一致，截断时保留完整字符。
            if (text.length() > SUMMARY_LIMIT) {
                int end = SUMMARY_LIMIT;
                text = text.substring(0, Character.isHighSurrogate(text.charAt(end - 1)) ? end - 1 : end);
            }
            if (!text.codePoints().allMatch(Character::isSpaceChar)) {
                details.put(key, text);
            }
        }
    }

    static String progressToolTitle(Map<String, Object> data) {
        if (data.get("toolTitle") instanceof String title && !title.isBlank()) {
            return title.strip();
        }
        return data.get("tool") instanceof String tool && !tool.isBlank() ? tool.strip() : "工具调用";
    }
}
