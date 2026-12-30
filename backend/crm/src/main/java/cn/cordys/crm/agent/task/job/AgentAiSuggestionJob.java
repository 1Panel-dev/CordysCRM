package cn.cordys.crm.agent.task.job;

import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.agent.client.AgentRunClient;
import cn.cordys.crm.agent.client.AgentRunFailure;
import cn.cordys.crm.agent.constants.AgentExecutionScene;
import cn.cordys.crm.agent.domain.AgentModel;
import cn.cordys.crm.agent.dto.AgentRunCreateRequest;
import cn.cordys.crm.agent.service.AgentModelSelector;
import cn.cordys.crm.agent.service.AgentUsageRecorder;
import cn.cordys.crm.agent.task.service.AgentRunMonitor;
import cn.cordys.crm.system.mapper.ExtUserMapper;
import cn.cordys.security.UserDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 系统内置 AI 行动建议发现 Job：每天凌晨按组织扫描所有启用用户，逐个创建标准 Agent Run。
 */
@Slf4j
@RequiredArgsConstructor
@Component("agentAiSuggestionJob")
public class AgentAiSuggestionJob {

    private static final String TRIGGER_TYPE_SCHEDULE = "SCHEDULE";
    private static final String ORG_ID = OrganizationContext.DEFAULT_ORGANIZATION_ID;

    private final ExtUserMapper extUserMapper;
    private final AgentRunClient agentRunClient;
    private final AgentModelSelector agentModelSelector;
    private final AgentRunMonitor agentRunMonitor;

    private static String buildPrompt() {
        return """
                [系统行动建议扫描] 在当前用户和组织范围内分析 CRM 数据，生成最多 10 条可执行行动建议。
                只使用必要的只读查询获取事实，不得编造数据。
                将候选建议一次性调用 ai_suggestion_candidate_batch_add 保存；字段应包含主题、概括、业务依据、可执行操作和按钮文案。
                没有可靠建议时不要创建记录，并用一句话说明原因。
                触发类型：%s。
                """.formatted(TRIGGER_TYPE_SCHEDULE);
    }

    /**
     * Quartz 入口（由 AgentAiSuggestionBootstrap 通过 JobDataMap 反射调用）。
     */
    public void scan() {
        AgentModel model = agentModelSelector.selectSystemModel(
                AgentExecutionScene.GENERAL_TASK, ORG_ID, null);
        if (model == null) {
            log.warn("[agent-ai-suggestion] no enabled model for GENERAL_TASK org={}, skip", ORG_ID);
            return;
        }

        Set<String> userIds = collectEnabledUserIds(ORG_ID);
        if (userIds.isEmpty()) {
            log.info("[agent-ai-suggestion] no enabled users in org={}", ORG_ID);
            return;
        }

        log.atInfo().addArgument(userIds::size).addArgument(ORG_ID)
                .log("[agent-ai-suggestion] submitting for {} user(s) in org={}");
        for (String userId : userIds) {
            try {
                AgentRunCreateRequest request = AgentRunCreateRequest.from(
                        UUID.randomUUID().toString(),
                        UUID.randomUUID().toString(),
                        buildPrompt(),
                        model,
                        null,
                        false);
                AgentRunClient.RunStatus response = agentRunClient.createBackgroundRun(request, userId, ORG_ID);
                String runId = response.getRunId();
                agentRunMonitor.watchUsage(runId, userId, ORG_ID,
                        request.getModel().getId(), AgentUsageRecorder.SYSTEM_USER);
                log.atInfo().addArgument(userId).addArgument(runId).addArgument(response::getStatus)
                        .log("[agent-ai-suggestion] submitted userId={} runId={} status={}");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                if (!AgentRunFailure.isMissingUserKey(e)) {
                    log.atError().addArgument(userId).addArgument(() -> e.getClass().getSimpleName())
                            .log("[agent-ai-suggestion] submit failed userId={} type={}");
                }
            }
        }
    }

    private Set<String> collectEnabledUserIds(String orgId) {
        Set<String> userIds = new LinkedHashSet<>();
        List<UserDTO> users = extUserMapper.selectNameAndEmail(orgId);
        for (UserDTO user : users) {
            if (Boolean.TRUE.equals(user.getEnable())) {
                userIds.add(user.getId());
            }
        }
        return userIds;
    }
}
