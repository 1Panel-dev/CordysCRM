package cn.cordys.crm.agent.chat;

import cn.cordys.common.uid.IDGenerator;
import cn.cordys.crm.agent.constants.AgentChatRole;
import cn.cordys.crm.agent.domain.AgentMessage;
import cn.cordys.crm.agent.domain.AgentModelUsage;
import cn.cordys.crm.agent.service.AgentUsageRecorder;

/**
 * 从已校验归属的终态构造一次对话的两条消息及其可选计量。未收到用量的本地拒绝不计调用。
 */
record AgentHistoryTurn(AgentMessage question, AgentMessage answer, AgentModelUsage usage) {

    static AgentHistoryTurn create(ChatRecordCollector collector, String orgId, String prefix, String content,
            long now) {
        String userId = collector.getUserId();
        var usage = collector.getTokenUsage() == null ? null : AgentUsageRecorder.buildUsage(
                collector.getRunId(), userId, orgId, collector.getModelId(), !collector.isFailed(),
                collector.getTokenUsage(), now);
        var question = message(collector, orgId, now);
        question.setRole(AgentChatRole.USER.name());
        question.setId(prefix == null ? IDGenerator.nextStr() : prefix + "0");
        question.setContent(content);
        var answer = message(collector, orgId, now);
        answer.setRole(AgentChatRole.ASSISTANT.name());
        answer.setId(prefix == null ? IDGenerator.nextStr() : prefix + "1");
        answer.setContent(collector.getAssistantReply());
        answer.setInputTokens(usage == null ? 0L : usage.getInputTokens());
        answer.setOutputTokens(usage == null ? 0L : usage.getOutputTokens());
        answer.setTotalTokens(usage == null ? 0L : usage.getTotalTokens());
        answer.setStatus(collector.getMessageStatus());
        return new AgentHistoryTurn(question, answer, usage);
    }

    private static AgentMessage message(ChatRecordCollector collector, String orgId, long now) {
        var message = new AgentMessage();
        message.setRunId(collector.getRunId());
        message.setConversationId(collector.getConversationId());
        message.setOrganizationId(orgId);
        message.setCreateUser(collector.getUserId());
        message.setUpdateUser(collector.getUserId());
        message.setUpdateTime(now);
        // 实际开始时间用于展示，会话内顺序由登记序号决定。
        message.setRegistrationSeq(collector.getRegistrationSeq());
        var startedAt = collector.getStartedAt();
        message.setCreateTime(startedAt == null ? now : startedAt.toEpochMilli());
        return message;
    }

    @Override
    public String toString() {
        return "AgentHistoryTurn[内容已隐藏]";
    }
}
