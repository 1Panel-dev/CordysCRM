package cn.cordys.crm.agent.chat;

import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.client.AgentRunClient;
import cn.cordys.crm.agent.client.AgentRunResult;
import cn.cordys.crm.agent.domain.AgentChatDispatch.Key;
import cn.cordys.crm.agent.domain.AgentWriteAction;
import cn.cordys.crm.agent.dto.AgentActionRequest;
import cn.cordys.crm.agent.dto.AgentActionRequest.Registered;
import cn.cordys.crm.agent.dto.AgentConfirmRequest;
import cn.cordys.crm.agent.dto.AgentConfirmResponse;
import cn.cordys.crm.agent.mapper.ExtAgentWriteActionMapper;
import cn.cordys.crm.agent.mapper.ExtAgentWriteActionMapper.Receipt;
import lombok.RequiredArgsConstructor;
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static cn.cordys.crm.agent.chat.AgentActionProposal.invalid;

/**
 * 写入提案以服务端派发凭据为信任边界。预览和每项工具参数由同一登记事务冻结。
 */
@Service
@RequiredArgsConstructor
public class AgentActionService {
    private final ExtAgentWriteActionMapper actions;
    private final AgentChatDispatchService dispatches;
    private final AgentDecisionDelivery delivery;

    private static boolean matchesPreview(AgentWriteAction action, AgentConfirmRequest request) {
        return action != null && action.writeId().equals(request.getWriteId())
                && Integer.valueOf(action.previewVersion()).equals(request.getPreviewVersion());
    }

    /**
     * Cockpit 允许在返回 202 前进入确认，必须先核对凭据并绑定同一运行。
     */
    @Transactional(timeout = 3, rollbackFor = Exception.class)
    public Registered register(AgentActionRequest input, String token, String user, String org) {
        AgentActionProposal.validate(input, token, user, org);
        String id = UUID.randomUUID().toString().replace("-", "");
        var items = AgentActionProposal.prepare(input, token, id);
        String digest = DigestUtils.sha256Hex(JSON.toJSONString(input));
        var key = new Key(org, user, input.requestId());
        long seq = bindProposal(key, input, token);
        long now = System.currentTimeMillis();
        var original = actions.proposal(seq, input.proposalId());
        if (original != null) {
            if (!digest.equals(original.proposalDigest()) || !original.pending(now)) {
                throw invalid();
            }
            return new Registered(original.writeId(), original.previewVersion(), original.expiresAt());
        }
        long expires = now + 300_000;
        actions.register(seq, input, id, digest, now, expires);
        actions.insertItems(id, items);
        return new Registered(id, 1, expires);
    }

    private long bindProposal(Key key, AgentActionRequest input, String token) {
        Long seq = actions.lockDispatch(key, input, DigestUtils.sha256Hex(token));
        if (seq == null) {
            throw invalid();
        }
        var run = new AgentRunClient.RunStatus();
        run.setRequestId(input.requestId());
        run.setRunId(input.runId());
        run.setConversationId(input.conversationId());
        run.setDispatchVersion(input.dispatchVersion());
        if (dispatches.bind(key, input.conversationId(), input.dispatchVersion(), run)) {
            throw invalid();
        }
        return seq;
    }

    /**
     * 只允许当前运行的未决提案恢复为可点击卡片，过滤迟到的旧确认。
     */
    public boolean visible(Map<?, ?> interaction, String runId, String user, String org) {
        if (!(interaction.get("interactionId") instanceof String dialog)
                || !(interaction.get("writeId") instanceof String writeId)
                || !(interaction.get("previewVersion") instanceof Integer version)
                || !(interaction.get("expiresAt") instanceof Long expires)
                || !"confirmation".equals(interaction.get("type"))) {
            return false;
        }
        var preview = actions.preview(dialog, user, org, runId, writeId, version, expires, System.currentTimeMillis());
        return preview != null && matchesContent(interaction, AgentRunResult.eventData(preview.content()));
    }

    private static boolean matchesContent(Map<?, ?> interaction, Map<String, Object> original) {
        return original.get("title") instanceof String title && title.equals(interaction.get("title"))
                && original.get("details") instanceof String details && details.equals(interaction.get("description"));
    }

    /**
     * 在数据库原子记录唯一决定后通知原执行者。重试只能投递同一版本和同一决定。
     * 无登记且未携带写入绑定时返回 {@code null}，交由原接口处理问答、第三方和旧版交互。
     */
    public AgentConfirmResponse confirm(String dialog, AgentConfirmRequest request, String user, String org) {
        var action = actions.find(dialog, user, org);
        if (action == null && request.getWriteId() == null && request.getPreviewVersion() == null) {
            return null;
        }
        if (!matchesPreview(action, request) || request.getOutcome() == AgentConfirmRequest.Outcome.ANSWERED) {
            return AgentConfirmResponse.expired(dialog);
        }
        String decision = request.getOutcome().name();
        if (action.decision() == null) {
            recordDecision(action, decision);
            // 并发请求可能已完成投递，仍以当前身份下同一预览的落库决定为准。
            action = actions.find(dialog, user, org);
        }
        if (!matchesDecision(action, request, decision)) {
            return AgentConfirmResponse.expired(dialog);
        }
        if (action.deliveredAt() == null) {
            delivery.send(action);
        }
        return AgentConfirmResponse.builder().success(true).dialogId(dialog).build();
    }

    private void recordDecision(AgentWriteAction action, String decision) {
        if (action.pending(System.currentTimeMillis()) && delivery.waiting(action)) {
            actions.decide(action, decision, System.currentTimeMillis());
        }
    }

    private static boolean matchesDecision(AgentWriteAction action, AgentConfirmRequest request, String decision) {
        return matchesPreview(action, request) && decision.equals(action.decision());
    }

    public List<Receipt> receipts(String id, String user, String org) {
        return actions.receipts(id, user, org);
    }
}
