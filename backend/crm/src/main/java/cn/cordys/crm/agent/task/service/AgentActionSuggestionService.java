package cn.cordys.crm.agent.task.service;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.pager.PageUtils;
import cn.cordys.common.pager.Pager;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.agent.client.AgentRunClient;
import cn.cordys.crm.agent.client.AgentRunFailure;
import cn.cordys.crm.agent.constants.AgentActionStatus;
import cn.cordys.crm.agent.constants.AgentExecutionScene;
import cn.cordys.crm.agent.domain.AgentActionSuggestion;
import cn.cordys.crm.agent.domain.AgentModel;
import cn.cordys.crm.agent.dto.AgentActionSuggestionQueryRequest;
import cn.cordys.crm.agent.dto.AgentActionSuggestionRequest;
import cn.cordys.crm.agent.dto.AgentActionSuggestionResponse;
import cn.cordys.crm.agent.dto.AgentRunCreateRequest;
import cn.cordys.crm.agent.mapper.ExtAgentActionSuggestionMapper;
import cn.cordys.crm.agent.service.AgentModelSelector;
import cn.cordys.mybatis.BaseMapper;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@Transactional(rollbackFor = Exception.class)
public class AgentActionSuggestionService {

    @Resource
    private BaseMapper<AgentActionSuggestion> agentActionSuggestionMapper;
    @Resource
    private ExtAgentActionSuggestionMapper extAgentActionSuggestionMapper;
    @Resource
    private AgentModelSelector agentModelSelector;
    @Resource
    private AgentRunClient agentRunClient;
    @Resource
    private AgentRunMonitor agentRunMonitor;

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    public Pager<List<AgentActionSuggestionResponse>> page(AgentActionSuggestionQueryRequest request, String orgId,
            String currentUser) {
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        return PageUtils.setPageInfo(page, extAgentActionSuggestionMapper.list(
                request, orgId, currentUser, AgentActionStatus.PENDING.name()));
    }

    public int batchAdd(List<AgentActionSuggestionRequest> requests, String currentUser, String orgId) {
        long now = System.currentTimeMillis();
        List<AgentActionSuggestion> suggestions = new ArrayList<>();
        for (AgentActionSuggestionRequest request : requests) {
            AgentActionSuggestion suggestion = BeanUtils.copyBean(new AgentActionSuggestion(), request);
            suggestion.setId(IDGenerator.nextStr());
            suggestion.setUserId(currentUser);
            suggestion.setOrganizationId(orgId);
            suggestion.setCreateUser(currentUser);
            suggestion.setCreateTime(now);
            suggestion.setStatus(AgentActionStatus.PENDING.name());
            suggestions.add(suggestion);
        }
        agentActionSuggestionMapper.batchInsert(suggestions);
        return suggestions.size();
    }

    public void ignore(String id, String currentUser, String orgId) {
        updateStatus(getSuggestion(id, currentUser, orgId).getId(), AgentActionStatus.ABANDONED);
    }

    /**
     * 提交建议：按用户点选的按钮组装上下文并创建标准 Agent Run。
     */
    public void submit(String id, String currentUser, String orgId, String label) {
        AgentActionSuggestion suggestion = getSuggestion(id, currentUser, orgId);
        submit(suggestion, buildRunRequest(suggestion, orgId, label), currentUser, orgId);
        updateStatus(suggestion.getId(), AgentActionStatus.CONFIRMED);
    }

    private AgentActionSuggestion getSuggestion(String id, String currentUser, String orgId) {
        AgentActionSuggestion suggestion = agentActionSuggestionMapper.selectByPrimaryKey(id);
        if (suggestion == null || !orgId.equals(suggestion.getOrganizationId()) || !currentUser.equals(
                suggestion.getUserId())) {
            throw new GenericException("建议记录不存在或无权处理");
        }
        if (suggestion.getStatus() != null && !AgentActionStatus.PENDING.name().equals(suggestion.getStatus())) {
            throw new GenericException("建议记录不存在或已处理");
        }
        return suggestion;
    }

    private void updateStatus(String id, AgentActionStatus status) {
        AgentActionSuggestion patch = new AgentActionSuggestion();
        patch.setId(id);
        patch.setStatus(status.name());
        agentActionSuggestionMapper.update(patch);
    }

    private AgentRunCreateRequest buildRunRequest(AgentActionSuggestion suggestion, String orgId, String label) {
        AgentModel model = agentModelSelector.selectSystemModel(
                AgentExecutionScene.GENERAL_TASK, orgId, null);
        if (model == null) {
            throw new GenericException(Translator.get("agent.model.not_exist"));
        }
        return AgentRunCreateRequest.from(
                UUID.randomUUID().toString(),
                UUID.randomUUID().toString(),
                buildMessage(suggestion, orgId, label),
                model,
                null,
                false);
    }

    /**
     * 组装用户点选的执行按钮上下文。
     */
    private String buildMessage(AgentActionSuggestion suggestion, String orgId, String label) {
        return "[用户已点选的 Agent 行动建议] 用户已点击「" + safe(label) + "」按钮，禁止再次询问确认，请直接执行。\n" +
                "\n" +
                "# 目标\n" +
                "执行下述建议中「" + safe(label) + "」对应的操作，并输出最终执行结果。\n" +
                "\n" +
                "# 输出格式（强制）\n" +
                "1. 直接给最终结论，正文开头即答案，禁止思考/推理/草稿与 <think> 等思维链标签。\n" +
                "2. 禁止 Markdown 富文本，仅 1-2 句中文，≤80 字。\n" +
                "3. 必须包含: 执行结果（成功/已完成/部分成功/失败/已跳过）+ 关键产出（ID/数量/链接择一）。\n" +
                "4. 条件不满足 → 「已跳过: <原因>」；工具失败 → 「失败: <工具名> <根因>」。\n" +
                "\n" +
                "# 建议内容\n" +
                "- 建议主题: " + safe(suggestion.getTopic()) + "\n" +
                "- 建议概括: " + safe(suggestion.getSummary()) + "\n" +
                "- 建议上下文: " + safe(suggestion.getContent()) + "\n" +
                "- 执行按钮: " + safe(label) + "\n" +
                "- 执行操作/上下文: " + safe(suggestion.getActions()) + "\n" +
                "\n" +
                "# 权限与边界\n" +
                "- 建议用户: " + safe(suggestion.getUserId()) + "\n" +
                "- 组织ID: " + safe(orgId) + "（数据归属）\n";
    }

    private void submit(
            AgentActionSuggestion suggestion,
            AgentRunCreateRequest request,
            String currentUser,
            String orgId) {
        try {
            AgentRunClient.RunStatus response = agentRunClient.createInteractiveRun(request, currentUser, orgId);
            String runId = response.getRunId();
            agentRunMonitor.watchUsage(runId, currentUser, orgId, request.getModel().getId(), currentUser);
            log.atInfo().addArgument(suggestion::getId).addArgument(runId).addArgument(response::getStatus)
                    .log("[agent-action-suggestion] Agent submitted suggestionId={} runId={} status={}");
        } catch (Exception e) {
            log.atError().addArgument(suggestion::getId).addArgument(() -> e.getClass().getSimpleName())
                    .log("[agent-action-suggestion] Agent submit failed suggestionId={} type={}");
            throw new GenericException(AgentRunFailure.friendlyMessage(e, "建议执行任务提交失败，请稍后重试"));
        }
    }
}
