package cn.cordys.crm.agent.service;

import cn.cordys.crm.agent.constants.AgentModelScopeConstants;
import cn.cordys.crm.agent.domain.AgentModel;
import cn.cordys.crm.agent.dto.AgentModelChatCandidate;
import cn.cordys.crm.agent.mapper.ExtAgentModelMapper;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

/**
 * 在创建运行之前确定唯一模型。每次查询至多解密一个模型，运行提交后不切换或重发。
 */
@Service
@RequiredArgsConstructor
public class AgentModelSelector {

    private final ExtAgentModelMapper models;

    /**
     * 仅实际采用的显式选择可以更新偏好，回落或重复选择不写入。
     */
    public static boolean shouldRemember(AgentModel selected, String requestedId) {
        return selected != null && StringUtils.isNotBlank(requestedId) && requestedId.equals(selected.getId())
                && !(selected instanceof AgentModelChatCandidate candidate && candidate.isPreferred());
    }

    private static boolean usable(AgentModel model) {
        return model != null && model.isEnable()
                && StringUtils.isNoneBlank(model.getId(), model.getModelName(), model.getApiKey());
    }

    /**
     * 显式选择失效时按对话选项顺序回落。未指定时优先使用个人偏好，其次使用组织内最早的可用系统模型。
     */
    public AgentModel selectForChat(String currentUser, String orgId, String requestedId) {
        if (StringUtils.isAnyBlank(currentUser, orgId)) {
            return null;
        }
        String modelId = StringUtils.isBlank(requestedId) ? null : requestedId;
        AgentModelChatCandidate selected = models.selectChatModel(orgId, currentUser, modelId);
        if (!usable(selected)) {
            return null;
        }
        if (AgentModelService.matchesScope(selected, currentUser, orgId, AgentModelScopeConstants.SYSTEM)) {
            return selected;
        }
        return (modelId != null || selected.isPreferred())
                && AgentModelService.matchesScope(selected, currentUser, orgId, AgentModelScopeConstants.USER)
                ? selected : null;
    }
}
