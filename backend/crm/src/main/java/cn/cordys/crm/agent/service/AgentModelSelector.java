package cn.cordys.crm.agent.service;

import cn.cordys.crm.agent.constants.AgentExecutionScene;
import cn.cordys.crm.agent.constants.AgentModelScopeConstants;
import cn.cordys.crm.agent.domain.AgentModel;
import cn.cordys.crm.agent.dto.AgentModelChatCandidate;
import cn.cordys.crm.agent.mapper.ExtAgentModelMapper;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.util.LinkedHashSet;
import java.util.List;

/**
 * 在创建运行之前确定唯一模型。每次查询至多解密一个模型，运行提交后不切换或重发。
 */
@Service
@RequiredArgsConstructor
public class AgentModelSelector {

    private final ExtAgentModelMapper models;
    private final AgentModelStrategyService strategies;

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
     * 显式选择不可用时按对话选项顺序回落。未指定时仅查个人偏好，无有效偏好再使用系统策略。
     */
    public AgentModel selectForChat(String currentUser, String orgId, String requestedId) {
        if (StringUtils.isAnyBlank(currentUser, orgId)) {
            return null;
        }
        String modelId = StringUtils.isBlank(requestedId) ? null : requestedId;
        AgentModelChatCandidate selected = models.selectChatModel(orgId, currentUser, modelId);
        if (usable(selected) && (
                AgentModelService.matchesScope(selected, currentUser, orgId, AgentModelScopeConstants.SYSTEM)
                        || AgentModelService.matchesScope(selected, currentUser, orgId, AgentModelScopeConstants.USER))
                && (modelId != null || selected.isPreferred())) {
            return selected;
        }
        return modelId == null ? selectSystemModel(AgentExecutionScene.CHAT, orgId, null) : null;
    }

    /**
     * 任务指定的模型优先，其次按场景配置的 ID 顺序选择，最后按创建时间选择组织内启用的系统模型。
     */
    public AgentModel selectSystemModel(AgentExecutionScene scene, String orgId, String taskModelId) {
        if (scene == null || StringUtils.isBlank(orgId)) {
            return null;
        }
        AgentModel selected = models.selectSystemModel(orgId, modelPriority(scene, orgId, taskModelId));
        return usable(selected) && AgentModelService.matchesScope(selected, null, orgId,
                AgentModelScopeConstants.SYSTEM) ? selected : null;
    }

    private List<String> modelPriority(AgentExecutionScene scene, String orgId, String taskModelId) {
        var strategy = strategies.forSelection(orgId);
        List<String> configured = switch (scene) {
            case CHAT, AI_SUMMARY, DATA_OVERVIEW, CRON_PARSE -> strategy.getChatModels();
            case GENERAL_TASK -> strategy.getTaskModels();
        };
        var priority = new LinkedHashSet<String>();
        if (StringUtils.isNotBlank(taskModelId)) {
            priority.add(taskModelId);
        }
        if (configured != null) {
            configured.stream().filter(StringUtils::isNotBlank).forEach(priority::add);
        }
        return List.copyOf(priority);
    }
}
