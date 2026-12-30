package cn.cordys.crm.agent.chat;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.chat.AgentChatAttachmentService.PreparedAttachments;
import cn.cordys.crm.agent.client.AgentRunClient;
import cn.cordys.crm.agent.domain.AgentChatDispatch;
import cn.cordys.crm.agent.domain.AgentChatDispatch.Key;
import cn.cordys.crm.agent.domain.AgentChatDispatch.State;
import cn.cordys.crm.agent.dto.AgentChatContext;
import cn.cordys.crm.agent.dto.AgentChatRequest;
import cn.cordys.crm.agent.dto.AgentRunCreateRequest;
import cn.cordys.crm.agent.mapper.ExtAgentChatRequestMapper;
import lombok.RequiredArgsConstructor;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.regex.Pattern;

/**
 * 流式请求的短事务边界。凭据、附件内容和外部 MCP 配置只随本次 HTTP 请求传递。
 * 领取后即使调用超时也不释放派发权，只允许按原请求与版本核对运行。
 */
@Service
@RequiredArgsConstructor
public class AgentChatDispatchService {

    private static final Pattern RUN_ID = Pattern.compile("[a-zA-Z0-9._:-]{1,32}");

    private final ExtAgentChatRequestMapper requests;
    private final AgentConversationService conversations;
    private final AgentChatAttachmentService attachments;

    /**
     * 先锁定或创建会话再登记请求。主键冲突、归属错误均回滚，事务完成后调用方才能发 accepted。
     */
    @Transactional(timeout = 3, rollbackFor = Exception.class)
    public long register(Key key, AgentChatRequest source, AgentRunCreateRequest run, PreparedAttachments prepared) {
        if (!key.requestId().equals(run.getRequestId()) || (StringUtils.isNotBlank(source.getConversationId())
                && !source.getConversationId().equals(run.getConversationId()))) {
            throw new GenericException("登记请求与派发输入不匹配");
        }
        if (StringUtils.isBlank(source.getConversationId())) {
            conversations.prepareConversation(run.getConversationId(), source.getMessage(),
                    key.userId(), key.organizationId());
        } else {
            conversations.lockConversation(run.getConversationId(), key.userId(), key.organizationId());
        }
        var input = new Input(source.getMessage(), run.getContext(), source.getAttachmentIds(), source.getPicIds());
        var model = run.getModel();
        var policy = new Policy(1, model.getId(), model.getVersion(), model.getName(), model.getProvider(),
                model.getContextWindow(), source.getMcpIds(), run.isProgress(), run.isRichAnswer(), source.isTrace());
        String snapshot = JSON.toJSONString(input);
        long now = System.currentTimeMillis();
        var row = new AgentChatDispatch();
        requests.register(key, run.getConversationId(), snapshot, JSON.toJSONString(policy), now,
                DigestUtils.sha256Hex(snapshot), row);
        if (row.getRegistrationSeq() == null || row.getRegistrationSeq() <= 0) {
            throw new GenericException("无法取得请求登记序号");
        }
        attachments.registerPrepared(prepared, key.organizationId(), run.getConversationId(), key.userId(), now);
        return row.getRegistrationSeq();
    }

    public AgentChatDispatch find(Key key) {
        return requests.find(key);
    }

    /**
     * 每个请求只有一次从版本 0 领取的机会，失败者不能调用创建接口。
     */
    @Transactional(timeout = 3, rollbackFor = Exception.class)
    public long claim(Key key, String conversationId, String token) {
        if (requests.claim(key, conversationId, System.currentTimeMillis(), DigestUtils.sha256Hex(token)) == 1) {
            return 1L;
        }
        var current = requests.find(key);
        if (current != null && current.getDispatchState() == State.CANCELLED) {
            return 0L;
        }
        throw new GenericException("请求不可重复派发，请查询原运行");
    }

    /**
     * 创建响应和按原请求补查可能同时到达。仅接受同一会话、派发版本和运行号，保留派发期间的取消意向。
     */
    @Transactional(timeout = 3, rollbackFor = Exception.class)
    public boolean bind(Key key, String conversationId, long version, AgentRunClient.RunStatus run) {
        if (StringUtils.isBlank(conversationId) || !matchesRun(run, key.requestId(), conversationId)
                || !validRunId(run.getRunId()) || version <= 0 || !Long.valueOf(version).equals(run.getDispatchVersion())) {
            throw new GenericException("运行与已登记的请求或派发版本不匹配");
        }
        requests.bind(key, conversationId, version, run.getRunId(), System.currentTimeMillis());
        var current = requests.find(key);
        if (!matchesBinding(current, run)) {
            throw new GenericException("运行与已绑定的请求不匹配");
        }
        return current.isCancelRequested();
    }

    static boolean matchesRun(AgentRunClient.RunStatus run, String requestId, String conversationId) {
        return run != null && StringUtils.isNoneBlank(run.getConversationId(), run.getRunId())
                && requestId.equals(run.getRequestId())
                && (conversationId == null || conversationId.equals(run.getConversationId()));
    }

    static boolean validRunId(String runId) {
        return runId != null && RUN_ID.matcher(runId).matches();
    }

    // 创建回执和重连续接都必须匹配已经绑定的完整身份。
    static boolean matchesBinding(AgentChatDispatch entry, AgentRunClient.RunStatus run) {
        return entry != null && entry.getDispatchState() == State.BOUND
                && run.getConversationId().equals(entry.getConversationId())
                && run.getRunId().equals(entry.getRunId())
                && Long.valueOf(entry.getDispatchVersion()).equals(run.getDispatchVersion());
    }

    /**
     * 明确拒绝才能封存，超时与连接错误不进入该状态。
     */
    public void reject(Key key, String conversationId, long version) {
        if (requests.reject(key, conversationId, version, System.currentTimeMillis()) != 1) {
            throw new GenericException("请求状态已变化，请核对原运行");
        }
    }

    /**
     * 与领取派发权竞争同一行。已派发的取消仍需交给执行者，不能提前报告停止成功。
     */
    @Transactional(timeout = 3, rollbackFor = Exception.class)
    public AgentChatDispatch cancel(Key key, String conversationId, String runId) {
        requests.cancel(key, System.currentTimeMillis());
        var current = requests.find(key);
        if (current == null || current.getDispatchState() == State.DELETED
                || (StringUtils.isNotBlank(conversationId) && current.getConversationId() != null
                && !conversationId.equals(current.getConversationId()))
                || (StringUtils.isNotBlank(runId) && !runId.equals(current.getRunId()))) {
            throw new GenericException("取消请求与原会话或运行不匹配");
        }
        return current;
    }

    record Input(String message, AgentChatContext context, List<String> attachmentIds, List<String> picIds) {
    }

    record Policy(int version, String modelId, Long modelVersion, String modelName, String provider,
                  Integer contextWindow, List<String> mcpIds, boolean progress, boolean richAnswer, boolean trace) {
    }
}
