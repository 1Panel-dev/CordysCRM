package cn.cordys.crm.agent.chat;

import cn.cordys.common.exception.GenericException;
import cn.cordys.crm.agent.client.AgentRunClient;
import cn.cordys.crm.agent.domain.AgentChatDispatch;
import cn.cordys.crm.agent.domain.AgentChatDispatch.Key;
import cn.cordys.crm.agent.domain.AgentChatDispatch.State;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;

import java.io.IOException;

/**
 * 先登记取消意向，再由原执行者确认终态。旧请求缺少登记行时先核实运行和会话。
 */
@Slf4j
@RequiredArgsConstructor
final class AgentChatCancellation {

    private final Key key;
    private final AgentRunClient client;
    private final AgentChatDispatchService dispatches;
    private final AgentConversationService conversations;

    void cancel(String conversationId, String runId) {
        if (key.requestId() == null) {
            if (StringUtils.isBlank(runId)) {
                throw new GenericException("必须指定运行 ID 或请求 ID");
            }
            notifyCancellation(client, runId, key);
            return;
        }
        if (StringUtils.isNotBlank(runId) && needsLegacyCheck()) {
            requireLegacyRun(conversationId, runId);
            notifyCancellation(client, runId, key);
            return;
        }
        var entry = dispatches.cancel(key, conversationId, runId);
        if (!isFinished(entry)) {
            notifyCancellation(client, entry.getRunId(), key);
        }
    }

    private boolean needsLegacyCheck() {
        var original = dispatches.find(key);
        return original == null || original.getConversationId() == null;
    }

    private static boolean isFinished(AgentChatDispatch entry) {
        return entry.getDispatchState() == State.REJECTED || entry.isSaved()
                || (entry.getDispatchState() == State.CANCELLED && entry.getConversationId() != null);
    }

    /**
     * 旧运行没有登记行，按原请求核对运行和会话，避免错误的组合取消其他运行或写入占位。
     */
    private void requireLegacyRun(String conversationId, String runId) {
        var run = findLegacyRun();
        String expected = StringUtils.isBlank(conversationId) ? null : conversationId;
        if (!AgentChatDispatchService.matchesRun(run, key.requestId(), expected) || run.getDispatchVersion() != null
                || !runId.equals(run.getRunId())) {
            throw new GenericException("取消请求与原会话或运行不匹配");
        }
        conversations.requireConversation(run.getConversationId(), key.userId(), key.organizationId());
    }

    private AgentRunClient.RunStatus findLegacyRun() {
        try {
            return client.findRunByRequest(key.requestId(), key.userId(), key.organizationId());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new GenericException("无法核验原运行，请稍后重试");
        } catch (IOException e) {
            throw new GenericException("无法核验原运行，请稍后重试");
        }
    }

    /**
     * 主动停止必须将通知失败反馈给调用方。派发尚未返回运行 ID 时按原请求号登记取消。
     */
    private static void notifyCancellation(AgentRunClient client, String runId, Key key) {
        try {
            if (StringUtils.isNotBlank(runId)) {
                client.cancelRun(runId, key.userId(), key.organizationId());
            } else {
                client.cancelRunByRequest(key.requestId(), key.userId(), key.organizationId());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new GenericException("暂时无法确认停止结果，请续接原请求");
        } catch (IOException e) {
            log.atWarn().addArgument(runId).addArgument(() -> e.getClass().getSimpleName())
                    .log("[agent-chat] cancellation unconfirmed: runId={} type={}");
            throw new GenericException("暂时无法确认停止结果，请续接原请求");
        }
    }

    /**
     * 派发或续接时补发已登记的停止意向。即使补发失败，仍需订阅真实终态。
     */
    static void retryCancellation(AgentRunClient client, String runId, Key key) {
        try {
            notifyCancellation(client, runId, key);
        } catch (GenericException e) {
            log.warn("[agent-chat] awaiting terminal event after cancellation: runId={}", runId);
        }
    }
}
