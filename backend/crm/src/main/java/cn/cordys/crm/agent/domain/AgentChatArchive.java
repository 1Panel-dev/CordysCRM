package cn.cordys.crm.agent.domain;

import lombok.Getter;
import lombok.Setter;

/**
 * 归档扫描只读取定位原运行和竞争补查权所需的字段。确认终态后才读取一份输入快照。
 */
public record AgentChatArchive(long registrationSeq, long archiveDueAt, int archiveAttempts,
                               String organizationId, String userId, String requestId,
                               String conversationId, long dispatchVersion, String runId) {

    public AgentChatDispatch.Key key() {
        return new AgentChatDispatch.Key(organizationId, userId, requestId);
    }

    @Getter
    @Setter
    public static class Snapshot {
        private int inputVersion;
        private String inputDigest;
        private String inputSnapshot;
        private String policySnapshot;
    }
}
