package cn.cordys.crm.agent.service;

import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.dto.AgentFeedbackResponse;
import cn.cordys.crm.agent.dto.AgentFeedbackResponse.Detail.Details;
import cn.cordys.crm.agent.dto.AgentFeedbackResponse.Detail.Progress;
import cn.cordys.crm.agent.mapper.ExtAgentFeedbackMapper.Turn;
import cn.cordys.crm.agent.utils.AgentMessageUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Set;
import java.util.StringJoiner;
import java.util.regex.Pattern;

/**
 * 提取反馈对应的问答和公开工具帧，不返回附件、页面上下文、来源或思考内容。
 */
final class AgentFeedbackText {

    private static final Set<String> PART_TYPES = Set.of("text", "image", "file", "context");
    private static final Set<String> TOOL_STATUSES = Set.of(
            "RUNNING", "SUCCESS", "FAILED", "CANCELLED", "PENDING", "UNKNOWN", "PARTIAL", "ENDED");
    private static final Pattern UNSAFE_CHAR = Pattern.compile("[\\p{Cc}\\p{Cf}\\p{Cs}\\p{Zl}\\p{Zp}]");
    private static final int MAX_PROGRESS_FRAMES = 256;
    private static final int MAX_PREFIX_CHARS = 1 << 20;
    private static final long MAX_SAFE_INTEGER = 9_007_199_254_740_991L;

    private AgentFeedbackText() {
    }

    static AgentFeedbackResponse.Detail extract(Turn turn) {
        String question = AgentMessageUtils.stripMcpRefs(message(turn.question(), false).text());
        Message answer = message(turn.answer(), true);
        return new AgentFeedbackResponse.Detail(question, answer.text(), answer.progress());
    }

    private record Message(String text, List<Progress> progress) {
    }

    /**
     * 新版富文本回答用 UTF-16 长度标记正文，旧版消息可能为普通文本或带运行帧的文本片段。
     */
    private static Message message(String raw, boolean assistant) {
        if (raw == null) {
            return new Message("", List.of());
        }
        String content = raw;
        if (raw.startsWith("[")) {
            try {
                JsonNode parts = JSON.MAPPER.readTree(raw);
                if (parts.isArray()) {
                    var texts = new StringJoiner("\n");
                    boolean structured = false;
                    for (JsonNode part : parts) {
                        String type = part.path("type").asString("");
                        structured |= PART_TYPES.contains(type);
                        if (!"text".equals(type) || !part.path("text").isString()) {
                            continue;
                        }
                        String value = part.get("text").asString();
                        JsonNode length = part.path("answerLength");
                        if (assistant && parts.size() == 1 && length.isInt() && length.intValue() > 0
                                && length.intValue() <= value.length()) {
                            int boundary = value.length() - length.intValue();
                            return new Message(value.substring(boundary), progress(value, boundary));
                        }
                        texts.add(value);
                    }
                    if (structured) {
                        content = texts.toString();
                    }
                }
            } catch (JacksonException ignored) {
                // 普通 Markdown 链接等也可能以左方括号开头。
            }
        }
        return new Message(assistant ? stripFrames(content) : content, List.of());
    }

    /**
     * 只解析富文本归档中正文边界之前的连续 JSON 对象。旧消息和正文中的协议示例均不能生成执行步骤。
     * 与 Agent 的回放窗口一致，过长时保留最近的帧，避免遗漏最后一次核验的结果。
     */
    private static List<Progress> progress(String content, int boundary) {
        if (boundary <= 0 || boundary > MAX_PREFIX_CHARS) {
            return List.of();
        }
        var frames = new ArrayDeque<Progress>();
        try (var parser = JSON.MAPPER.createParser(content.substring(0, boundary))) {
            while (parser.nextToken() != null) {
                JsonNode frame = JSON.MAPPER.readTree(parser);
                if (!frame.isObject()) {
                    return List.of();
                }
                Progress step = toolFrame(frame);
                if (step == null || (!frames.isEmpty() && step.sequence() <= frames.getLast().sequence())) {
                    continue;
                }
                if (frames.size() == MAX_PROGRESS_FRAMES) {
                    frames.removeFirst();
                }
                frames.addLast(step);
            }
        } catch (JacksonException ignored) {
            // 展示帧损坏不影响已明确分隔的最终回答。
            return List.of();
        }
        return List.copyOf(frames);
    }

    /**
     * 逐项投影公开字段，原始参数、工具结果和任意扩展字段一律不传递。开始帧只有输入摘要。
     */
    private static Progress toolFrame(JsonNode frame) {
        JsonNode version = frame.path("schemaVersion");
        if (!version.isInt() || version.intValue() != 2 || !"executing".equals(frame.path("stage").asString(""))) {
            return null;
        }
        Long sequence = safeNumber(frame.path("sequence"));
        String id = displayText(frame.path("actionId"));
        String title = displayText(frame.path("actionTitle"));
        String status = frame.path("status").asString("");
        if (sequence == null || sequence == 0 || id == null || title == null || !TOOL_STATUSES.contains(status)) {
            return null;
        }
        boolean running = "RUNNING".equals(status);
        JsonNode details = frame.path("details");
        String input = displayText(details.path("input"));
        String output = running ? null : displayText(details.path("output"));
        Details summaries = input == null && output == null ? null : new Details(input, output);
        Long duration = running ? null : safeNumber(frame.path("durationMs"));
        return new Progress(2, sequence, id, title, "executing", status, summaries, duration);
    }

    private static String displayText(JsonNode node) {
        if (!node.isString()) {
            return null;
        }
        String value = node.asString();
        return value.length() <= 240 && !value.isBlank() && !UNSAFE_CHAR.matcher(value).find() ? value : null;
    }

    private static Long safeNumber(JsonNode node) {
        if (!node.isIntegralNumber() || !node.canConvertToLong()) {
            return null;
        }
        long number = node.longValue();
        return number >= 0 && number <= MAX_SAFE_INTEGER ? number : null;
    }

    /**
     * 旧版按顺序拼接运行帧、进度帧与正文。只跳过已识别的帧，保留作为答案返回的普通 JSON。
     */
    private static String stripFrames(String content) {
        int offset = 0;
        try (var parser = JSON.MAPPER.createParser(content)) {
            while (offset < content.length() && content.charAt(offset) == '{') {
                JsonNode frame = JSON.MAPPER.readTree(parser);
                boolean run = frame.has("runId") && frame.has("conversationId");
                boolean progress = frame.has("actionId") && frame.has("stage") && frame.has("status");
                if (!run && !progress) {
                    break;
                }
                offset = Math.toIntExact(parser.currentLocation().getCharOffset());
            }
        } catch (JacksonException ignored) {
            // 最后一帧后直接拼接正文，正文允许以非 JSON 的花括号开头。
        }
        String answer = content.substring(offset);
        if (answer.startsWith("<think>")) {
            int end = answer.indexOf("</think>");
            return end < 0 ? "" : answer.substring(end + "</think>".length()).stripLeading();
        }
        return answer;
    }
}
