package cn.cordys.crm.agent.chat;

import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.domain.AgentChatArchive;
import cn.cordys.crm.agent.domain.AgentChatDispatch.Key;
import cn.cordys.crm.agent.domain.AgentTrace;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.RejectedExecutionException;

import static cn.cordys.crm.agent.chat.AgentChatEventAdapter.runFrame;

/**
 * 原始订阅与补查归档共用同一历史事务。只有首次写入成功才能提交执行日志。
 */
@Slf4j
@Service
@RequiredArgsConstructor
class AgentChatHistory {

    private final AgentConversationService agentConversationService;
    private final AgentHistoryExecutor agentHistoryExecutor;
    private final AgentTraceService agentTraceService;
    private final AgentActionService actions;

    void archiveCompletedChat(Key key, ChatRecordCollector collector) {
        if (!collector.isDone()) {
            return;
        }
        // 长连接阻塞读取和历史落库使用不同的线程池，队列已满时由当前线程兜底。
        Runnable archive = () -> saveHistory(collector, key.userId(), key.organizationId());
        try {
            agentHistoryExecutor.execute(archive);
        } catch (RejectedExecutionException e) {
            log.atWarn().addArgument(collector::getConversationId)
                    .log("[agent-chat] history executor unavailable: conversationId={}");
            archive.run();
        }
    }

    /**
     * 补查已核对归属和版本，只复用首帧、终态和历史事务处理。没有原始进度，不伪造中间过程。
     */
    void archiveSnapshot(AgentChatArchive item, String runId, AgentChatArchive.Snapshot input,
            Map<String, Object> snapshot) {
        var collector = restore(item, runId, input);
        var adapter = new AgentChatEventAdapter(actions, false, false, collector, item.userId(), item.organizationId(),
                item.dispatchVersion());
        collector.recordStart(snapshot.get("createdAt"));
        collector.appendFrame(runFrame(collector.getConversationId(), collector.getRunId(), null).data());
        switch (String.valueOf(snapshot.get("status"))) {
            case "completed" -> adapter.completed(snapshot, null);
            case "failed" -> adapter.failed(snapshot, null, false);
            case "cancelled" -> adapter.failed(snapshot, null, true);
            default -> throw new IllegalArgumentException("原运行尚未结束");
        }
        saveHistory(collector, item.userId(), item.organizationId());
    }

    /**
     * 输入摘要和两份快照版本通过后，仅恢复历史与计量所需信息，不重新加载模型或工具配置。
     */
    private static ChatRecordCollector restore(AgentChatArchive item, String runId,
            AgentChatArchive.Snapshot snapshot) {
        var input = readInput(snapshot);
        var policy = readPolicy(snapshot.getPolicySnapshot());
        var collector = new ChatRecordCollector(item.requestId(), item.conversationId(), input.message(), item.userId(),
                input.attachmentIds(), input.picIds());
        collector.setRegistrationSeq(item.registrationSeq());
        collector.setContext(input.context());
        collector.setModelId(policy.modelId());
        collector.setRunId(runId);
        return collector;
    }

    private static AgentChatDispatchService.Input readInput(AgentChatArchive.Snapshot snapshot) {
        String json = snapshot.getInputSnapshot();
        if (snapshot.getInputVersion() != 1 || StringUtils.isAnyBlank(json, snapshot.getInputDigest())
                || !DigestUtils.sha256Hex(json).equals(snapshot.getInputDigest())) {
            throw new IllegalStateException("原请求输入快照不完整");
        }
        var input = JSON.parseObject(json, AgentChatDispatchService.Input.class);
        if (input == null) {
            throw new IllegalStateException("原请求输入快照为空");
        }
        return input;
    }

    private static AgentChatDispatchService.Policy readPolicy(String json) {
        var policy = StringUtils.isBlank(json) ? null : JSON.parseObject(json, AgentChatDispatchService.Policy.class);
        if (policy == null || policy.version() != 1 || StringUtils.isBlank(policy.modelId())) {
            throw new IllegalStateException("原请求策略不可用");
        }
        return policy;
    }

    /**
     * 历史事务提交并归还连接后标记可回放，再把快照交给独立的日志线程。
     */
    void saveHistory(ChatRecordCollector collector, String userId, String orgId) {
        long callTime = System.currentTimeMillis();
        boolean inserted;
        try {
            inserted = agentConversationService.saveHistory(collector, userId, orgId);
        } catch (RuntimeException e) {
            log.atError().addArgument(collector::getConversationId).addArgument(collector::getRunId)
                    .addArgument(() -> e.getClass().getSimpleName())
                    .log("[agent-chat] save history failed: conversationId={} runId={} type={}");
            return;
        }
        if (!inserted) {
            return;
        }
        try {
            AgentTrace trace = new AgentTrace();
            trace.setName(AgentConversationService.messageTitle(collector.getUserMessage()));
            trace.setStatus(collector.traceStatus());
            trace.setOperator(userId);
            trace.setRunId(collector.getRunId());
            trace.setOrganizationId(orgId);
            trace.setCallTime(callTime);
            trace.setCallIp(collector.getCallIp());
            var snapshot = collector.traceSnapshot();
            agentHistoryExecutor.executeTrace(trace.getRunId(), orgId, snapshot.contentChars(),
                    () -> agentTraceService.saveTraceWithEvent(trace, snapshot));
        } catch (RuntimeException e) {
            log.atWarn().addArgument(collector::getRunId).addArgument(orgId)
                    .addArgument(() -> e.getClass().getSimpleName())
                    .log("[agent-chat] prepare trace failed: runId={} orgId={} error={}");
        }
    }
}
