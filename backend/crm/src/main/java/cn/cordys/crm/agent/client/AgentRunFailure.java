package cn.cordys.crm.agent.client;

import java.io.IOException;
import java.net.ConnectException;
import java.net.http.HttpTimeoutException;
import java.util.concurrent.TimeoutException;

/**
 * 将 Cockpit 的传输故障和明确拒绝转换为业务可判断的语义，不向调用方暴露错误响应体。
 */
public final class AgentRunFailure {

    private AgentRunFailure() {
    }

    /**
     * 仅用于事件订阅。409 表示该实例无法接管仍在运行的任务，不能将它当作业务失败落库。
     */
    static boolean isRetryableStreamFailure(Throwable error) {
        if (error instanceof AgentHttpException http) {
            return http.status() == 409;
        }
        return !isMissingUserKey(error)
                && (error instanceof IOException || error instanceof TimeoutException);
    }

    /**
     * 允许后台任务从网关故障和临时限流恢复。凭证无效和运行不存在不能通过长时间重试解决。
     */
    public static boolean isRetryableMonitorFailure(Throwable error) {
        if (error instanceof AgentHttpException http) {
            int status = http.status();
            return status == 408 || status == 409 || status == 429 || status >= 500;
        }
        return isRetryableStreamFailure(error);
    }

    public static boolean isMissingUserKey(Throwable error) {
        return error instanceof AgentHttpClient.MissingUserKeyException;
    }

    public static boolean isNotFound(Throwable error) {
        return error instanceof AgentHttpException http && http.status() == 404;
    }

    /**
     * 只记录明确拒绝的创建请求。超时、未指明类型的冲突、断连和网关故障时原运行可能已被受理。
     */
    public static boolean isCreateRejected(Throwable error) {
        return isMissingUserKey(error) || error instanceof AgentHttpClient.RequestPreparationException
                || error instanceof AgentHttpException http && http.creationRejected();
    }

    static boolean isExpiredInteraction(Throwable error) {
        return error instanceof AgentHttpException http && http.interactionExpired();
    }

    public static boolean isConversationBusy(Throwable error) {
        return error instanceof AgentHttpException http && http.conversationBusy();
    }

    /**
     * 把 Agent 调用异常翻译成可展示给用户的友好文案。
     * HTTP 状态通过类型传递，不解析异常字符串。
     */
    public static String friendlyMessage(Throwable failure, String fallback) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof AgentHttpClient.MissingUserKeyException) {
                return cause.getMessage();
            }
            if (cause instanceof ConnectException || cause instanceof HttpTimeoutException) {
                return fallback;
            }
            if (cause instanceof AgentHttpException error) {
                return error.friendlyMessage(fallback);
            }
        }
        return fallback;
    }
}
