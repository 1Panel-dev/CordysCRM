package cn.cordys.crm.agent.chat;

import cn.cordys.crm.agent.dto.AgentChatContext;
import cn.cordys.crm.agent.dto.AgentMessageContentPart;
import cn.cordys.crm.agent.dto.AgentRunAttachment;
import cn.cordys.crm.system.domain.Attachment;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * 运行请求和历史消息使用相同的媒体类型映射。文件扩展名只用于显示，不能作为内容安全校验。
 */
final class AgentAttachmentContent {

    private static final Map<String, String> CONTENT_TYPES = Map.ofEntries(
            Map.entry("png", "image/png"), Map.entry("jpg", "image/jpeg"), Map.entry("jpeg", "image/jpeg"),
            Map.entry("gif", "image/gif"), Map.entry("svg", "image/svg+xml"), Map.entry("webp", "image/webp"),
            Map.entry("bmp", "image/bmp"), Map.entry("pdf", "application/pdf"), Map.entry("txt", "text/plain"),
            Map.entry("json", "application/json"), Map.entry("csv", "text/csv"));

    private AgentAttachmentContent() {
    }

    static String extension(String name) {
        return StringUtils.substringAfterLast(StringUtils.defaultString(name), ".").toLowerCase(Locale.ROOT);
    }

    private static String resolveContentType(String name) {
        return CONTENT_TYPES.getOrDefault(extension(name), "application/octet-stream");
    }

    static AgentRunAttachment forRun(String name, byte[] bytes) {
        var item = new AgentRunAttachment();
        item.setName(name);
        item.setContentType(resolveContentType(name));
        item.setData(Base64.getEncoder().encodeToString(bytes));
        return item;
    }

    /**
     * 组装历史消息中用户消息的结构化内容：文本片段在前，附件和图片按传入顺序追加，最后保留本轮页面与引用信息。
     * 附件/图片类型由调用方按 ID 来源区分，这里只读取附件元信息，不读文件内容。
     */
    static List<AgentMessageContentPart> history(
            String message, List<String> attachmentIds, List<String> picIds, AgentChatContext context,
            Function<String, Attachment> lookup) {
        List<AgentMessageContentPart> parts = new ArrayList<>();
        if (StringUtils.isNotBlank(message)) {
            parts.add(AgentMessageContentPart.builder().type("text").text(message).build());
        }
        appendAttachmentParts(parts, attachmentIds, lookup, "file");
        appendAttachmentParts(parts, picIds, lookup, "image");
        if (context != null) {
            parts.add(AgentMessageContentPart.builder().type("context").context(context).build());
        }
        return parts;
    }

    private static void appendAttachmentParts(List<AgentMessageContentPart> parts, List<String> ids,
            Function<String, Attachment> lookup, String type) {
        if (CollectionUtils.isEmpty(ids)) {
            return;
        }
        for (String attachmentId : ids) {
            Attachment stored = lookup.apply(attachmentId);
            String contentType = resolveContentType(stored.getName());
            parts.add(AgentMessageContentPart.builder()
                    .type(type)
                    .fileId(stored.getId())
                    .name(stored.getName())
                    .contentType(contentType)
                    .size(stored.getSize())
                    .build());
        }
    }
}
