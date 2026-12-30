package cn.cordys.crm.agent.chat;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.crm.agent.chat.AgentChatRequestFactory.PreparedRun;
import cn.cordys.crm.agent.client.AgentRunClient;
import cn.cordys.crm.agent.client.AgentRunFailure;
import cn.cordys.crm.agent.domain.AgentChatDispatch.Key;
import cn.cordys.crm.agent.dto.AgentChatRequest;
import cn.cordys.crm.agent.dto.AgentChatResponse;
import cn.cordys.crm.agent.dto.AgentConfirmRequest;
import cn.cordys.crm.agent.dto.AgentConfirmResponse;
import cn.cordys.crm.agent.dto.AgentFeedbackRequest;
import cn.cordys.crm.agent.service.AgentUsageRecorder;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 聊天入口统一解析身份与请求号，协调原始订阅和终态归档。重连与取消沿用同一归属范围。
 */
@Slf4j
@Service
public class AgentChatService {

    @Resource
    private AgentRunClient agentRunClient;
    @Resource
    private AgentChatRequestFactory requests;
    @Resource
    private AgentConversationService agentConversationService;
    @Resource
    private AgentChatDispatchService dispatches;
    @Resource
    private AgentActionService actions;
    @Resource
    private AgentChatHistory history;
    @Resource
    private AgentChatAttachmentService agentChatAttachmentService;
    @Resource
    private AgentUsageRecorder agentUsageRecorder;

    private static String requireRequestId(String value) {
        String id = AgentMessageIds.normalizeRequestId(value);
        if (id == null) {
            throw new GenericException("请求ID无效");
        }
        return id;
    }

    public AgentChatResponse chat(AgentChatRequest request, String currentUser, String orgId) {
        String conversationId = null;
        try {
            String requestId = requireRequestId(StringUtils.getIfBlank(request.getRequestId(), IDGenerator::nextStr));
            var key = new Key(orgId, currentUser, requestId);
            if (StringUtils.isNotBlank(request.getRequestId()) && dispatches.find(key) != null) {
                return new AgentChatResponse("请求已登记，请查询原请求", null, null);
            }
            conversationId = IDGenerator.nextStr();
            log.atInfo().addArgument(conversationId).addArgument(request::getModelId)
                    .log("[agent-chat.sync] conversationId={} model={}");
            var prepared = prepare(request, conversationId, key, false);
            requests.rememberModel(prepared, key);
            AgentChatResponse response = agentRunClient.callSync(prepared.run(), currentUser, orgId);
            agentUsageRecorder.recordByModelId(response.getRunId(), currentUser, orgId,
                    response.getModelId(), true, response.getUsage());
            return response;
        } catch (GenericException e) {
            return new AgentChatResponse(StringUtils.defaultIfBlank(e.getMessage(), "对话请求无效"), conversationId,
                    null);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return syncFailure(conversationId, e);
        } catch (IOException | RuntimeException e) {
            return syncFailure(conversationId, e);
        }
    }

    private static AgentChatResponse syncFailure(String conversationId, Exception failure) {
        log.atWarn().addArgument(conversationId).addArgument(() -> failure.getClass().getSimpleName())
                .log("[agent-chat.sync] call failed: conv={} type={}");
        return new AgentChatResponse(AgentRunFailure.friendlyMessage(failure, "对话服务暂不可用，请稍后重试"),
                conversationId, null);
    }

    /**
     * 在切换到流式线程之前保留请求来源。终态后提交一次历史写入，重连回放不重复保存。
     */
    public Flux<ServerSentEvent<String>> chatStream(
            AgentChatRequest request, String currentUser, String orgId, String callIp) {
        boolean isNewConversation = StringUtils.isBlank(request.getConversationId());
        String conversationId = isNewConversation ? IDGenerator.nextStr() : request.getConversationId();
        String requestId = requireRequestId(StringUtils.getIfBlank(request.getRequestId(), IDGenerator::nextStr));
        ChatRecordCollector collector = new ChatRecordCollector(
                requestId, conversationId, request.getMessage(),
                currentUser, request.getAttachmentIds(), request.getPicIds());
        collector.setContext(request.getContext());
        collector.setCallIp(StringUtils.left(StringUtils.trimToNull(callIp), 50));

        // 注册与领取分别提交短事务。accepted 只说明输入已登记，浏览器断开后原订阅仍继续处理。
        var key = new Key(orgId, currentUser, requestId);
        var submission = new AgentChatSubmission(key, agentRunClient, agentConversationService, dispatches, actions,
                requests, agentChatAttachmentService);
        var preparation = Mono.fromCallable(() -> prepare(request, conversationId, key, true));
        return submission.submit(request, preparation, collector)
                .doFinally(signal -> history.archiveCompletedChat(key, collector))
                // 浏览器断开只取消观察者，原订阅继续到生成结束。
                .cache(0);
    }

    private PreparedRun prepare(AgentChatRequest request, String conversationId, Key key, boolean streaming) {
        requireIdentity(key.userId(), key.organizationId());
        // 同步和流式入口共用防重检查，先于偏好写入。服务端本次生成的请求号无需查库。
        if (StringUtils.isNotBlank(request.getRequestId()) && savedConversations(
                List.of(key.requestId()), key.userId(), key.organizationId()).containsKey(key.requestId())) {
            throw new GenericException("请求已保存，请从历史对话查看结果");
        }
        return requests.prepare(request, conversationId, key, streaming);
    }

    private static void requireIdentity(String currentUser, String orgId) {
        if (StringUtils.isAnyBlank(currentUser, orgId)) {
            throw new GenericException("当前用户或组织无效，请重新登录");
        }
    }

    /**
     * 续接时按本次客户端能力决定是否转发预览。终态与已归档历史始终使用完整答复。
     */
    public Flux<ServerSentEvent<String>> reconnect(
            String conversationId,
            String requestId,
            long lastSequence,
            String currentUser,
            String orgId,
            boolean answerPreview) {
        requireIdentity(currentUser, orgId);
        boolean missingRun = StringUtils.isBlank(conversationId);
        if (StringUtils.isBlank(requestId) || lastSequence < 0 || (missingRun && lastSequence != 0)) {
            throw new GenericException("conversationId、requestId 和 lastSequence 不合法");
        }

        var key = new Key(orgId, currentUser, requireRequestId(requestId));
        return new AgentChatReplay(key, agentRunClient, agentConversationService, dispatches, actions)
                .reconnect(conversationId, lastSequence, answerPreview);
    }

    public Map<String, Boolean> getRequestCompletion(List<String> requestIds, String currentUser, String orgId) {
        // 会话可能已被删除。一次批量查询核验当前仍可读取的历史，避免过期的就绪标记误报。
        Map<String, String> ready = savedConversations(requestIds, currentUser, orgId);
        Map<String, Boolean> statuses = new LinkedHashMap<>();
        for (String requestId : requestIds) {
            statuses.put(requestId, ready.containsKey(requestId));
        }
        return statuses;
    }

    private Map<String, String> savedConversations(List<String> requestIds, String currentUser, String orgId) {
        try {
            return agentConversationService.savedConversations(requestIds, currentUser, orgId);
        } catch (RuntimeException e) {
            log.atWarn().addArgument(() -> e.getClass().getSimpleName())
                    .log("[agent-chat] history lookup failed: {}");
            throw new GenericException("查询对话状态失败，请稍后重试");
        }
    }

    /**
     * 先提交取消意向，再通知 Cockpit。派发前已取消的登记行不可能被领取。
     */
    public void cancelRun(String conversationId, String runId, String requestId, String currentUser, String orgId) {
        requireIdentity(currentUser, orgId);
        var key = new Key(orgId, currentUser, StringUtils.isBlank(requestId) ? null : requireRequestId(requestId));
        new AgentChatCancellation(key, agentRunClient, dispatches, agentConversationService)
                .cancel(conversationId, runId);
    }

    /**
     * 沿用 Agent 对运行归属的校验，只提交标准标签。外部请求成功后再启动本地事务保存说明。
     */
    public void submitFeedback(String runId, boolean helpful, AgentFeedbackRequest request, String userId,
            String orgId) {
        requireIdentity(userId, orgId);
        var feedback = helpful ? AgentFeedback.EMPTY : AgentFeedback.parse(request);
        try {
            agentRunClient.submitFeedback(runId, helpful, feedback.labels(), userId, orgId);
            agentConversationService.feedback(runId, helpful, feedback, userId, orgId);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw feedbackFailure(runId, e);
        } catch (IOException e) {
            throw feedbackFailure(runId, e);
        }
    }

    private static GenericException feedbackFailure(String runId, Exception failure) {
        log.atWarn().addArgument(runId).addArgument(() -> failure.getClass().getSimpleName())
                .log("[agent-chat] feedback failed: runId={} type={}");
        return new GenericException(AgentRunFailure.friendlyMessage(failure, "反馈提交失败，请稍后重试"));
    }

    public void cancelFeedback(String runId, String userId, String orgId) {
        agentConversationService.feedback(runId, null, AgentFeedback.EMPTY, userId, orgId);
    }

    public AgentConfirmResponse respondToInteraction(String interactionId, AgentConfirmRequest request,
            String userId, String orgId) {
        var decision = actions.confirm(interactionId, request, userId, orgId);
        return decision != null ? decision : agentRunClient.respondToInteraction(interactionId, request, userId, orgId);
    }
}
