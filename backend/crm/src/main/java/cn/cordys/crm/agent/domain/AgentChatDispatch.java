package cn.cordys.crm.agent.domain;

import lombok.Getter;
import lombok.Setter;

/**
 * 流式请求的派发状态。查询不读取原始输入和策略，避免通过重连暴露请求内容。
 */
@Getter
@Setter
public class AgentChatDispatch {

    private Long registrationSeq;
    private String conversationId;
    private State dispatchState;
    private long dispatchVersion;
    private String runId;
    private boolean cancelRequested;
    private boolean saved;
    public enum State {
        REGISTERED, DISPATCHING, BOUND, CANCELLED, REJECTED, DELETED
    }

    public record Key(String organizationId, String userId, String requestId) {
    }
}
