package cn.cordys.crm.agent.mcp;

import cn.cordys.crm.agent.dto.AgentRunMcpServer;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * 远程服务导入和运行时共用一种解析规则。仅接受 HTTP 传输，连接前由 Cockpit 校验地址和请求头。
 */
final class AgentMcpServerParser {

    private AgentMcpServerParser() {
    }

    static AgentRunMcpServer parse(String name, Object config) {
        if (name == null || name.isBlank() || !(config instanceof Map<?, ?> fields)) {
            throw new IllegalArgumentException("MCP 服务名称或结构无效");
        }
        var remote = remoteConfig(fields);
        if (remote.containsKey("command") || !(remote.get("url") instanceof String url) || url.isBlank()) {
            throw new IllegalArgumentException("仅支持远程 MCP 服务");
        }
        return new AgentRunMcpServer(name, remoteType(remote), url, remoteHeaders(remote.get("headers")));
    }

    private static String remoteType(Map<?, ?> config) {
        String resolved = null;
        for (String field : List.of("type", "transport", "transportType")) {
            Object value = config.get(field);
            if (value == null || value instanceof String text && text.isBlank()) {
                continue;
            }
            String type = normalizeTransport(value);
            if (resolved != null && !resolved.equals(type)) {
                throw new IllegalArgumentException("MCP 传输协议冲突");
            }
            resolved = type;
        }
        return Objects.requireNonNullElse(resolved, "sse");
    }

    private static String normalizeTransport(Object value) {
        if (!(value instanceof String type)) {
            throw new IllegalArgumentException("MCP 传输协议必须为文本");
        }
        return switch (type.trim().toLowerCase(Locale.ROOT)) {
            case "sse" -> "sse";
            case "http", "streamable-http", "streamable_http", "streamablehttp" -> "streamable-http";
            default -> throw new IllegalArgumentException("不支持的 MCP 传输协议");
        };
    }

    /**
     * 兼容嵌套 transport；重复字段冲突时不猜测目标或鉴权配置。
     */
    private static Map<?, ?> remoteConfig(Map<?, ?> config) {
        if (!(config.get("transport") instanceof Map<?, ?> transport)) {
            return config;
        }
        String type = remoteType(transport);
        Map<Object, Object> flattened = new LinkedHashMap<>(config);
        flattened.put("transport", type);
        for (String field : List.of("url", "headers", "command")) {
            if (transport.containsKey(field)) {
                if (config.containsKey(field) && !Objects.equals(config.get(field), transport.get(field))) {
                    throw new IllegalArgumentException("嵌套 MCP 配置冲突");
                }
                flattened.put(field, transport.get(field));
            }
        }
        return flattened;
    }

    private static Map<String, String> remoteHeaders(Object headers) {
        if (headers == null) {
            return Map.of();
        }
        if (!(headers instanceof Map<?, ?> values)) {
            throw new IllegalArgumentException();
        }
        Map<String, String> result = new LinkedHashMap<>();
        for (var entry : values.entrySet()) {
            if (!(entry.getKey() instanceof String name) || !(entry.getValue() instanceof String value)) {
                throw new IllegalArgumentException();
            }
            result.put(name, value);
        }
        return Map.copyOf(result);
    }
}
