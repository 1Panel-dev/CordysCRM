package cn.cordys.crm.agent.domain;

/**
 * 只查询决定和关联标识。查询、投递和重连不读取受保护的写入参数。
 */
public record AgentWriteAction(
        String writeId, String interactionId, String proposalDigest, int previewVersion, long expiresAt,
        String decision, Long deliveredAt, String organizationId, String userId, String requestId,
        String conversationId, String runId, long dispatchVersion, boolean active) {

    public boolean pending(long now) {
        return active && decision == null && expiresAt > now;
    }
}
