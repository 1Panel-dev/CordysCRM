package cn.cordys.crm.system.service;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.util.JSON;
import org.apache.commons.lang3.StringUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.net.URI;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * 校验和规范化 Tiptap 文档，图片引用只来自正文树中 image 节点的 attrs.src。
 */
public final class RichTextDocument {
    public static final String PREVIEW_PATH = "/rich-text/image/preview/";
    private static final int VERSION = 1;

    private static final Pattern IMAGE_PATH = Pattern.compile(PREVIEW_PATH + "([0-9]{1,32})");
    private static final Set<String> IMAGE_ATTRIBUTES = Set.of("src", "alt", "title", "width", "height");
    private static final Set<String> LINK_SCHEMES = Set.of("http", "https", "mailto", "tel");
    private static final Set<String> PLAIN_TEXT_BLOCK_NODES = Set.of("paragraph", "heading", "codeBlock",
            "horizontalRule", "tableRow");

    private RichTextDocument() {
    }

    public static Content parse(Object value) {
        if (value == null) {
            return new Content(null, Set.of());
        }
        // 原地清空字段时仍写入一个空文档，确保选择性更新可以覆盖旧正文。
        ObjectNode fieldValue;
        if (value instanceof String json && StringUtils.isBlank(json)) {
            fieldValue = JSON.MAPPER.createObjectNode().put("version", VERSION);
            fieldValue.putObject("doc").put("type", "doc");
        } else {
            fieldValue = read(value);
        }
        ObjectNode document = documentRoot(fieldValue);
        Set<String> images = new TreeSet<>();
        visit(document, images, Map.of());
        if (document.path("content").isEmpty()) {
            document.putArray("content").addObject().put("type", "paragraph");
        }
        return new Content(fieldValue, images);
    }

    /**
     * 读取 Blob 中的 JSON 文档，也可读取接口传入的文档对象。
     */
    public static ObjectNode read(Object value) {
        if (value == null) {
            return null;
        }
        try {
            JsonNode node = value instanceof String json ? JSON.MAPPER.readTree(json) : JSON.MAPPER.valueToTree(value);
            if (node instanceof ObjectNode fieldValue) {
                if (fieldValue.has("version") || fieldValue.has("doc")) {
                    JsonNode version = fieldValue.path("version");
                    if (!version.isIntegralNumber() || !version.canConvertToInt() || version.intValue() != VERSION
                            || !(fieldValue.path("doc") instanceof ObjectNode doc)
                            || !"doc".equals(doc.path("type").asString()) || !doc.path("content").isArray()) {
                        throw invalidDocument();
                    }
                    // 只保留约定的外层字段，正文校验和图片改写都从 doc 节点开始。
                    fieldValue.retain("version", "doc");
                    return fieldValue;
                }
                if ("doc".equals(fieldValue.path("type").asString())) {
                    return fieldValue;
                }
            }
        } catch (JacksonException | IllegalArgumentException e) {
            throw invalidDocument();
        }
        throw invalidDocument();
    }

    private static ObjectNode documentRoot(ObjectNode fieldValue) {
        return fieldValue.get("doc") instanceof ObjectNode doc ? doc : fieldValue;
    }

    /**
     * 提取富文本文档中的纯文本内容，用于操作日志等不支持图片的场景。
     * <p>
     * 支持 Tiptap 文档对象、版本化文档 JSON 字符串及历史纯文本值；图片节点保留替代文字或链接地址，无法解析时返回空串。
     * </p>
     *
     * @param value 字段值，可为 {@code null}、文档对象或 JSON 字符串
     * @return 纯文本内容，入参为 {@code null} 时返回 {@code null}
     */
    public static String toPlainText(Object value) {
        if (value == null) {
            return null;
        }
        JsonNode root;
        if (value instanceof String text) {
            if (StringUtils.isBlank(text)) {
                return StringUtils.EMPTY;
            }
            try {
                root = JSON.MAPPER.readTree(text);
            } catch (JacksonException | IllegalArgumentException e) {
                // 历史日志可能保存纯文本而非文档 JSON
                return text;
            }
        } else {
            try {
                root = JSON.MAPPER.valueToTree(value);
            } catch (JacksonException | IllegalArgumentException e) {
                return StringUtils.EMPTY;
            }
        }
        if (root == null || root.isNull()) {
            return StringUtils.EMPTY;
        }
        if (!root.isObject() && !root.isArray()) {
            return root.asString();
        }
        JsonNode document = root.path("doc").isObject() ? root.path("doc") : root;
        StringBuilder text = new StringBuilder();
        appendPlainText(document, text);
        return text.toString().replaceAll("\\n{3,}", "\n\n").stripTrailing();
    }

    private static void appendPlainText(JsonNode node, StringBuilder text) {
        if (node == null || node.isNull()) {
            return;
        }
        if (node.isArray()) {
            for (JsonNode child : node) {
                appendPlainText(child, text);
            }
            return;
        }
        if (!node.isObject()) {
            if (node.isString()) {
                text.append(node.asString());
            }
            return;
        }
        String type = node.path("type").asString();
        if ("image".equals(type)) {
            appendImageText(node.path("attrs"), text);
            return;
        }
        if ("hardBreak".equals(type)) {
            text.append('\n');
            return;
        }
        if ("text".equals(type)) {
            if (node.path("text").isString()) {
                text.append(node.path("text").asString());
            }
            return;
        }
        JsonNode content = node.path("content");
        if (content.isArray()) {
            for (JsonNode child : content) {
                appendPlainText(child, text);
            }
        }
        if (PLAIN_TEXT_BLOCK_NODES.contains(type)) {
            text.append('\n');
        }
    }

    /**
     * 图片节点不渲染图片本身，依次保留替代文字、标题或链接地址作为可读文本。
     */
    private static void appendImageText(JsonNode attrs, StringBuilder text) {
        for (String field : new String[] { "alt", "title", "src" }) {
            JsonNode value = attrs.path(field);
            if (value.isString() && StringUtils.isNotBlank(value.asString())) {
                text.append(value.asString());
                return;
            }
        }
    }

    static boolean isDocument(Map<?, ?> value) {
        return "doc".equals(value.get("type"))
                || value.get("doc") instanceof Map<?, ?> doc && "doc".equals(doc.get("type"));
    }

    public static String withoutManagedImages(String value) {
        Content content = parse(value);
        if (!content.images().isEmpty()) {
            throw new GenericException("Images are not supported by this rich text write operation");
        }
        return content.json();
    }

    private static void visit(ObjectNode node, Set<String> images, Map<String, String> replacements) {
        if (!node.path("type").isString() || node.has("text") && !node.path("text").isString()) {
            throw invalidDocument();
        }
        if (node.path("attrs") instanceof ObjectNode attrs) {
            removeEventAttributes(attrs);
        }
        if (node.has("marks")) {
            if (!(node.path("marks") instanceof ArrayNode marks)) {
                throw invalidDocument();
            }
            for (int i = marks.size() - 1; i >= 0; i--) {
                if (!(marks.get(i) instanceof ObjectNode mark) || !mark.path("type").isString()) {
                    throw invalidDocument();
                }
                if (mark.path("attrs") instanceof ObjectNode attrs) {
                    removeEventAttributes(attrs);
                }
                if ("link".equals(mark.path("type").asString())
                        && !safeLink(mark.path("attrs").path("href").asString())) {
                    marks.remove(i);
                }
            }
        }
        if (!node.has("content")) {
            return;
        }
        if (!(node.path("content") instanceof ArrayNode children)) {
            throw invalidDocument();
        }
        for (int i = children.size() - 1; i >= 0; i--) {
            if (!(children.get(i) instanceof ObjectNode child)) {
                throw invalidDocument();
            }
            if ("image".equals(child.path("type").asString())) {
                var matcher = IMAGE_PATH.matcher(child.path("attrs").path("src").asString());
                if (!matcher.matches()) {
                    children.remove(i);
                    continue;
                }
                String id = matcher.group(1);
                images.add(id);
                ObjectNode attrs = (ObjectNode) child.path("attrs");
                attrs.put("src", PREVIEW_PATH + replacements.getOrDefault(id, id));
                attrs.properties().removeIf(entry -> !IMAGE_ATTRIBUTES.contains(entry.getKey())
                        || !entry.getValue().isValueNode());
                child.remove("content");
            }
            visit(child, images, replacements);
        }
    }

    private static void removeEventAttributes(ObjectNode attrs) {
        attrs.properties().removeIf(entry -> entry.getKey().toLowerCase(Locale.ROOT).startsWith("on"));
    }

    private static boolean safeLink(String href) {
        try {
            URI uri = URI.create(href);
            return !href.isBlank() && (uri.getScheme() == null
                    || LINK_SCHEMES.contains(uri.getScheme().toLowerCase(Locale.ROOT)));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static GenericException invalidDocument() {
        return new GenericException(CrmHttpResultCode.VALIDATE_FAILED, "Invalid Tiptap rich text document");
    }

    public record Content(ObjectNode document, Set<String> images) {
        public String json() {
            return document == null ? null : JSON.toJSONString(document);
        }

        String rewriteImages(Map<String, String> replacements) {
            ObjectNode copy = document.deepCopy();
            visit(documentRoot(copy), new TreeSet<>(), replacements);
            return JSON.toJSONString(copy);
        }
    }
}
