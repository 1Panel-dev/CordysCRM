package cn.cordys.crm.agent.client;

import cn.cordys.common.util.JSON;
import org.apache.commons.lang3.StringUtils;
import tools.jackson.core.JacksonException;

import java.io.IOException;
import java.io.Serial;
import java.util.List;
import java.util.Map;

/**
 * HTTP 响应的已知失败语义。异常消息只记录状态码，调用者按操作选择可展示内容。
 */
final class AgentHttpException extends IOException {
    @Serial
    private static final long serialVersionUID = 1L;

    private final int statusCode;
    private final String detail;
    private final boolean busy;

    private AgentHttpException(int status, Map<?, ?> body) {
        super("Agent HTTP " + status);
        statusCode = status;
        detail = responseMessage(body);
        busy = status == 409 && "urn:cordys:agent:conversation-busy".equals(body.get("type"))
                && "/api/v1/runs".equals(body.get("instance"));
    }

    static AgentHttpException from(int status, String body) {
        return new AgentHttpException(status, parseBody(body));
    }

    private static Map<?, ?> parseBody(String body) {
        if (StringUtils.isNotBlank(body)) {
            try {
                Map<?, ?> parsed = JSON.MAPPER.readValue(body, Map.class);
                if (parsed != null) {
                    return parsed;
                }
            } catch (JacksonException ignored) {
                // 网关可能只返回 HTML 或截断的 JSON，保留 HTTP 状态，绝不转发原文。
            }
        }
        return Map.of();
    }

    private static String responseMessage(Map<?, ?> response) {
        for (String field : List.of("message", "detail", "error")) {
            if (response.get(field) instanceof String message && !message.isBlank()) {
                return message;
            }
        }
        return null;
    }

    int status() {
        return statusCode;
    }

    boolean conversationBusy() {
        return busy;
    }

    boolean interactionExpired() {
        return statusCode == 404 && "交互已失效".equals(detail);
    }

    /** 请求超时、客户端断开和未标明原因的冲突均不能证明创建失败。 */
    boolean creationRejected() {
        return statusCode >= 400 && statusCode < 500 && statusCode != 408 && statusCode != 499
                && (statusCode != 409 || busy);
    }

    String friendlyMessage(String fallback) {
        return switch (statusCode) {
            case 400 -> StringUtils.defaultIfBlank(detail, "请求参数有误，请检查后重试");
            case 401 -> "Agent 访问凭证已失效, 请重新登录后重试";
            case 403 -> "Agent 权限不足, 请联系管理员开通";
            case 409 -> "对话服务繁忙, 请稍后重试";
            default -> fallback;
        };
    }
}
