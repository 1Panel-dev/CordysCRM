package cn.cordys.crm.agent.chat;

import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.dto.AgentChatContext;
import cn.cordys.crm.agent.dto.ModelTokenUsage;
import lombok.Getter;
import lombok.Setter;
import org.apache.commons.lang3.StringUtils;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 单次对话的历史收集器。只接收可归档事件，终态之后不再更改正文与计量。
 */
public class ChatRecordCollector {

    private static final String MESSAGE_STATUS_DONE = "done";
    private static final String MESSAGE_STATUS_STOPPED = "stopped";
    private static final String MESSAGE_STATUS_FAILED = "failed";
    private static final String STOPPED_ERROR_CODE = "STOPPED";
    private static final String TEXT = "text";

    @Getter
    private final String conversationId;
    @Getter
    private final String requestId;
    @Getter
    private final String userId;
    @Getter
    private final String userMessage;
    @Getter
    private final List<String> attachmentIds;
    @Getter
    private final List<String> picIds;
    private final List<String> frames = new ArrayList<>();
    private String assistantReply;
    private final AgentChatTrace trace = new AgentChatTrace();
    @Getter
    @Setter
    private Long registrationSeq;
    @Getter
    @Setter
    private String runId;
    @Getter
    @Setter
    private String callIp;
    @Getter
    @Setter
    private AgentChatContext context;
    @Getter
    private Instant startedAt;
    @Getter
    private String modelId;
    @Getter
    private ModelTokenUsage tokenUsage;
    @Getter
    private String messageStatus;

    public ChatRecordCollector(String requestId, String conversationId, String userMessage, String userId,
            List<String> attachmentIds, List<String> picIds) {
        this.requestId = requestId;
        this.conversationId = conversationId;
        this.userMessage = userMessage;
        this.userId = userId;
        this.attachmentIds = attachmentIds;
        this.picIds = picIds;
    }

    /**
     * 仅拼接适配器生成的运行和进度帧。运行 ID 在订阅前已绑定，不能从展示内容反推归属。
     */
    void appendFrame(String frame) {
        if (!isDone() && frame != null) {
            frames.add(frame);
        }
    }

    /**
     * 仅在校验同一运行的重置事件后调用。历史与页面一起丢弃过期展示帧，等待快照重发首帧。
     * 快照不回放工具事件，执行日志里已经确认的工具结果和异常计数仍需保留。
     */
    void resetDisplayFrames() {
        if (!isDone()) {
            frames.clear();
        }
    }

    /**
     * 只接收已明确拒绝、失败或取消的终态。断流时保留未完成状态，交给原请求补查。
     */
    void completeFailure(String message, boolean cancelled) {
        if (isDone()) {
            return;
        }
        messageStatus = cancelled ? MESSAGE_STATUS_STOPPED : MESSAGE_STATUS_FAILED;
        trace.recordFailure(cancelled ? STOPPED_ERROR_CODE : null, message);
        finishReply(message);
    }

    /**
     * 封装成功历史并返回对应的 done 元信息。仅信任 run.completed 的结构化字段，正文始终按文本保存。
     */
    public Map<String, Object> completeAnswer(Map<?, ?> output, String answer) {
        if (isDone()) {
            return Map.of();
        }
        finishReply(answer);
        messageStatus = MESSAGE_STATUS_DONE;
        if (!Boolean.TRUE.equals(output.get("richAnswer")) || answer.isBlank() || !answer.equals(output.get(TEXT))) {
            return Map.of();
        }

        Map<String, Object> metadata = new LinkedHashMap<>();
        List<Map<String, String>> sources = AnswerSources.parse(output.get("sources"));
        if (!sources.isEmpty()) {
            metadata.put("sources", sources);
        }
        if (Boolean.TRUE.equals(output.get("retryUnsafe"))) {
            metadata.put("retryUnsafe", true);
        }

        Map<String, Object> part = new LinkedHashMap<>();
        part.put("type", TEXT);
        part.put(TEXT, assistantReply);
        // 保留旧版读取的完整前缀。新版按 Java 和 JS 一致的 UTF-16 长度分离正文。
        part.put("answerLength", answer.length());
        part.putAll(metadata);
        assistantReply = JSON.toJSONString(List.of(part));
        // 历史通过 answerLength 识别新版正文，实时流通过 done 中的标记识别。
        metadata.put("richAnswer", true);
        return metadata;
    }

    /**
     * 实时派发和归档回放均以首次登记的模型为准，事件正文不能替换计量归属。
     */
    public void setModelId(String modelId) {
        if (!isDone() && StringUtils.isBlank(this.modelId)) {
            this.modelId = modelId;
        }
    }

    /**
     * Agent v1 的终态用量已包含本次运行的全部请求，只按服务端选定的模型 ID 记一次。
     */
    public void collectUsage(ModelTokenUsage usage) {
        if (!isDone() && tokenUsage == null && usage != null && StringUtils.isNotBlank(modelId)) {
            tokenUsage = usage;
        }
    }

    public boolean isDone() {
        return messageStatus != null;
    }

    public boolean isFailed() {
        return MESSAGE_STATUS_FAILED.equals(messageStatus) || isStopped();
    }

    /** 终态只保留归档用的正文，及时释放进度帧，避免长期持有大回答的可扩容缓冲区。 */
    private void finishReply(String answer) {
        frames.add(answer);
        assistantReply = String.join("", frames);
        frames.clear();
    }

    public String getAssistantReply() {
        return assistantReply == null ? String.join("", frames) : assistantReply;
    }

    /**
     * 只使用 Agent 同一时钟产生的开始、终态时间，缺少时间时不推算耗时。
     */
    void recordStart(Object occurredAt) {
        startedAt = AgentChatTrace.eventTime(occurredAt);
    }

    void recordTool(Map<String, Object> step) {
        if (!isDone()) {
            trace.recordTool(step);
        }
    }

    /**
     * 在收到终态时提取白名单字段，后续归档队列不再持有整份响应。
     */
    void setResponse(Map<String, Object> response) {
        if (!isDone()) {
            trace.recordResponse(response);
        }
    }

    String traceStatus() {
        if (isStopped()) {
            return "cancelled";
        }
        if (isFailed() || !isDone()) {
            return "failed";
        }
        return trace.hasToolIssues() ? "partial" : "success";
    }

    TraceSnapshot traceSnapshot() {
        return new TraceSnapshot(userMessage, trace.snapshot(modelId, startedAt, !isDone() && runId != null));
    }

    /**
     * 有效 runId：优先 Agent 回传的真实 runId；未产生则回退到请求级唯一的 requestId。
     */
    public String getEffectiveRunId() {
        return StringUtils.isNotBlank(this.runId) ? this.runId : this.requestId;
    }

    /**
     * 该轮是否被手动中止（由前端兼容层的 STOPPED error 事件标记）。
     */
    public boolean isStopped() {
        return MESSAGE_STATUS_STOPPED.equals(this.messageStatus);
    }

    /** 来源与引用序号一一对应，无效来源整组丢弃，不影响正文和重复提交风险标记。 */
    private static final class AnswerSources {
        private static final Set<String> SOURCE_TYPES = Set.of(
                "customer", "lead", "contact", "opportunity", "contract", "followPlan", "followRecord");
        private static final Pattern SOURCE_ID = Pattern.compile(AgentChatContext.RECORD_ID);

        private AnswerSources() {
        }

        private static List<Map<String, String>> parse(Object raw) {
            if (!(raw instanceof List<?> items) || items.isEmpty() || items.size() > 10) {
                return List.of();
            }
            List<Map<String, String>> sources = new ArrayList<>(items.size());
            for (Object item : items) {
                Map<String, String> source = answerSource(item);
                if (source.isEmpty()) {
                    return List.of();
                }
                sources.add(source);
            }
            return sources;
        }

        private static Map<String, String> answerSource(Object item) {
            if (item instanceof Map<?, ?> source && source.size() == 2
                    && source.get("type") instanceof String type && SOURCE_TYPES.contains(type)
                    && source.get("id") instanceof String recordId && SOURCE_ID.matcher(recordId).matches()) {
                return Map.of("type", type, "id", recordId);
            }
            return Map.of();
        }
    }

    record TraceSnapshot(String userMessage, Map<String, Object> fields) {
        private static final String ANSWER = "answer";
        private static final String SHORT_ESCAPES = "\"\\\b\f\n\r\t";

        /**
         * 接近容量时只对小体积的元数据计量，剩余字节留给答案。按 JSON 转义规则线性扫描，
         * 避免超长答案反复生成整份 JSON 和 UTF-8 数组。其他字段已有独立上限。
         */
        private static byte[] fitTrace(Map<String, Object> trace, int maxBytes) {
            String answer = (String) trace.get(ANSWER);
            // 单个控制字符转义后最多占 6 字节。常见短回答只编码一次。
            if (answer == null || answer.length() <= maxBytes / 6) {
                byte[] bytes = utf8Json(trace);
                if (bytes.length <= maxBytes) {
                    return bytes;
                }
            }
            if (answer != null) {
                trace.put(ANSWER, "");
                int available = maxBytes - utf8Json(trace).length;
                int end = jsonPrefixEnd(answer, available);
                if (end < answer.length()) {
                    trace.put("answerTruncated", true);
                    trace.putIfAbsent("answerLength", answer.codePointCount(0, answer.length()));
                    end = jsonPrefixEnd(answer, maxBytes - utf8Json(trace).length);
                }
                trace.put(ANSWER, answer.substring(0, end));
                byte[] bytes = utf8Json(trace);
                if (bytes.length <= maxBytes) {
                    return bytes;
                }
            }
            // 意外的编码配置或容量过小，至少保留截断标记。
            return "{\"truncated\":true}".getBytes(StandardCharsets.UTF_8);
        }

        private static byte[] utf8Json(Map<String, Object> trace) {
            return JSON.toJSONString(trace).getBytes(StandardCharsets.UTF_8);
        }

        private static int jsonPrefixEnd(String value, int available) {
            int remaining = available;
            int index = 0;
            while (index < value.length()) {
                int codePoint = value.codePointAt(index);
                remaining -= jsonByteLength(codePoint);
                if (remaining < 0) {
                    break;
                }
                index += Character.charCount(codePoint);
            }
            return index;
        }

        /**
         * 按 JSON 转义后的 UTF-8 字节数计算。其他控制字符使用六个字节的 Unicode 转义。
         */
        private static int jsonByteLength(int codePoint) {
            if (codePoint < 0x80) {
                if (SHORT_ESCAPES.indexOf(codePoint) >= 0) {
                    return 2;
                }
                return codePoint < 0x20 ? 6 : 1;
            }
            if (codePoint < 0x800) {
                return 2;
            }
            return codePoint < 0x10000 ? 3 : 4;
        }

        @Override
        public String toString() {
            return "TraceSnapshot[contentChars=" + contentChars() + "]";
        }

        int contentChars() {
            return StringUtils.length(userMessage) + (fields.get(ANSWER) instanceof String answer ? answer.length()
                    : 0);
        }

        /**
         * 仅在保存日志时生成副本。兼容旧版 VARCHAR 的字符上限与新版 BLOB 的字节上限。
         * 超限时保留首尾，避免遗漏用户在粘贴材料后补充的问题。省略标记也计入容量。
         */
        String tracePrompt(int charLimit, int maxBytes) {
            if (userMessage == null) {
                return null;
            }
            String text = limitCharacters(charLimit);
            if (text.length() <= maxBytes / 3) {
                return text;
            }
            byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
            if (bytes.length <= maxBytes) {
                return text;
            }
            return limitUtf8(bytes, maxBytes);
        }

        private String limitCharacters(int charLimit) {
            if (charLimit <= 0 || userMessage.length() <= charLimit
                    || userMessage.codePointCount(0, userMessage.length()) <= charLimit) {
                return userMessage;
            }
            int tail = charLimit / 4;
            int head = charLimit - tail - 1;
            return userMessage.substring(0, userMessage.offsetByCodePoints(0, head)) + "…"
                    + userMessage.substring(userMessage.offsetByCodePoints(userMessage.length(), -tail));
        }

        private static String limitUtf8(byte[] bytes, int maxBytes) {
            int available = maxBytes - "…".getBytes(StandardCharsets.UTF_8).length;
            if (available < 0) {
                return "";
            }
            int head = available * 3 / 4;
            int tail = bytes.length - (available - head);
            while ((bytes[head] & 0xc0) == 0x80) {
                head--;
            }
            while (tail < bytes.length && (bytes[tail] & 0xc0) == 0x80) {
                tail++;
            }
            return new String(bytes, 0, head, StandardCharsets.UTF_8) + "…"
                    + new String(bytes, tail, bytes.length - tail, StandardCharsets.UTF_8);
        }

        byte[] traceBytes(String prompt, int maxBytes) {
            Map<String, Object> trace = new LinkedHashMap<>(fields);
            if (prompt != null && !prompt.equals(userMessage)) {
                trace.put("promptTruncated", true);
                trace.put("promptLength", userMessage.codePointCount(0, userMessage.length()));
            }
            return fitTrace(trace, maxBytes);
        }
    }
}
