package cn.cordys.crm.agent.workbench;

import cn.cordys.common.dto.RoleDataScopeDTO;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.util.Translator;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.agent.client.AgentRunClient;
import cn.cordys.crm.agent.client.AgentRunFailure;
import cn.cordys.crm.agent.constants.AgentExecutionScene;
import cn.cordys.crm.agent.dto.AgentRunCreateRequest;
import cn.cordys.crm.agent.dto.AgentWorkbenchRequest;
import cn.cordys.crm.agent.service.AgentModelSelector;
import cn.cordys.crm.agent.service.AgentUsageRecorder;
import cn.cordys.security.SessionUser;
import cn.cordys.security.SessionUtils;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AgentWorkbenchService {

    private static final String GENERATE_FAILED_MESSAGE = "数据概览生成失败，请稍后重试";
    private static final String AI_SUMMARY_FAILED_MESSAGE = "AI 解读生成失败，请稍后重试";
    private static final String OVERVIEW_CACHE_PREFIX = "smart:data-overview:";
    private static final String AI_SUMMARY_CACHE_PREFIX = "smart:ai-summary:";

    private final AgentRunClient agentRunClient;
    private final AgentModelSelector agentModelSelector;
    private final AgentWorkbenchCache cache;
    private final AgentUsageRecorder agentUsageRecorder;

    private static String buildDataOverviewPrompt(String focus, String role) {
        String scope = StringUtils.isBlank(focus) ? "根据当前角色选择最重要的业务指标" : focus.trim();
        return """
                生成 CRM 智能工作台的数据概览。当前角色：%s；关注范围：%s。
                按需调用只读工具获取真实数据，禁止写操作和编造数据。
                只输出可直接嵌入页面的 HTML 片段，不要 Markdown、代码围栏、脚本、样式表或思考过程。
                内容包含核心指标、变化或风险、需要关注的业务项和下一步建议；数据不足时明确说明。
                """.formatted(roleText(role), scope);
    }

    private static String buildAiSummaryPrompt(String focus, String role) {
        String normalizedFocus = StringUtils.trimToEmpty(focus);
        String focusInstruction = StringUtils.isBlank(normalizedFocus)
                ? "当前未提供明确关注范围。请先根据用户角色判断其最关心的业务主题，然后调用必要的只读查询或统计工具补齐数据。"
                : "用户关注范围为「" + normalizedFocus + "」。请围绕该范围解读，并在缺少必要数据时调用只读工具补齐上下文。";
        return """
                你是 CRM 智能工作台的 AI 内容解读助手。当前角色：%s。
                %s
                输出必须包含核心结论、关键发现、风险或机会、建议下一步。
                只调用与当前解读直接相关的只读工具，禁止写操作和重复查询。
                使用简体中文 Markdown；不要输出思考过程、工具明细、原始 JSON 或接口日志；数据不足时明确写“暂无法确认”。
                """.formatted(roleText(role), focusInstruction);
    }

    private static String roleText(String role) {
        return StringUtils.isBlank(role) ? "未识别" : role.trim();
    }

    private static String stripHtmlFence(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        if (trimmed.length() >= 10 && trimmed.startsWith("```html") && trimmed.endsWith("```")) {
            return trimmed.substring(7, trimmed.length() - 3).trim();
        }
        return trimmed;
    }

    public String getDataOverview() {
        return cache.getOrGenerate(OVERVIEW_CACHE_PREFIX, false, () -> generateOverview(null));
    }

    public String regenerateDataOverview(AgentWorkbenchRequest request) {
        return cache.getOrGenerate(OVERVIEW_CACHE_PREFIX, true, () -> generateOverview(request.getFocus()));
    }

    public String getAiSummary() {
        return cache.getOrGenerate(AI_SUMMARY_CACHE_PREFIX, false, () -> generateSummary(null));
    }

    public String regenerateAiSummary(AgentWorkbenchRequest request) {
        return cache.getOrGenerate(AI_SUMMARY_CACHE_PREFIX, true, () -> generateSummary(request.getFocus()));
    }

    private String generateOverview(String focus) {
        String prompt = buildDataOverviewPrompt(focus, currentUserRole());
        return stripHtmlFence(generate(AgentExecutionScene.DATA_OVERVIEW, prompt, GENERATE_FAILED_MESSAGE));
    }

    private String generateSummary(String focus) {
        String prompt = buildAiSummaryPrompt(focus, currentUserRole());
        return generate(AgentExecutionScene.AI_SUMMARY, prompt, AI_SUMMARY_FAILED_MESSAGE);
    }

    private String generate(AgentExecutionScene scene, String prompt, String failureMessage) {
        String orgId = OrganizationContext.getOrganizationId();
        String userId = SessionUtils.getUserId();
        var model = agentModelSelector.selectSystemModel(scene, orgId, null);
        if (model == null) {
            throw new GenericException(Translator.get("agent.model.not_exist"));
        }
        var request = AgentRunCreateRequest.from(UUID.randomUUID().toString(), UUID.randomUUID().toString(),
                prompt, model, null, false);
        try {
            var result = agentRunClient.callSync(request, userId, orgId);
            agentUsageRecorder.recordByModelId(result.getRunId(), userId, orgId, result.getModelId(), true,
                    result.getUsage());
            return result.getAnswer();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new GenericException(failureMessage, e);
        } catch (IOException e) {
            throw new GenericException(AgentRunFailure.friendlyMessage(e, failureMessage), e);
        }
    }

    private String currentUserRole() {
        SessionUser user = SessionUtils.getUser();
        if (user == null || user.getRoles() == null || user.getRoles().isEmpty()) {
            return "";
        }
        return user.getRoles().stream()
                .map(RoleDataScopeDTO::getName)
                .filter(StringUtils::isNotBlank)
                .collect(Collectors.joining("、"));
    }

}
