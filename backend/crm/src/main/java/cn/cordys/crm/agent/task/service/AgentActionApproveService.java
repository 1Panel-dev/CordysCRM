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
import cn.cordys.crm.agent.domain.AgentActionApprove;
import cn.cordys.crm.agent.domain.AgentModel;
import cn.cordys.crm.agent.dto.AgentActionApproveQueryRequest;
import cn.cordys.crm.agent.dto.AgentActionApproveRequest;
import cn.cordys.crm.agent.dto.AgentActionApproveResponse;
import cn.cordys.crm.agent.dto.AgentRunCreateRequest;
import cn.cordys.crm.agent.mapper.ExtAgentActionApproveMapper;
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
public class AgentActionApproveService {

    @Resource
    private BaseMapper<AgentActionApprove> agentActionApproveMapper;
    @Resource
    private ExtAgentActionApproveMapper extAgentActionApproveMapper;
    @Resource
    private AgentUserResolver agentUserResolver;
    @Resource
    private AgentModelSelector agentModelSelector;
    @Resource
    private AgentRunClient agentRunClient;
    @Resource
    private AgentRunMonitor agentRunMonitor;

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    public Pager<List<AgentActionApproveResponse>> page(AgentActionApproveQueryRequest request, String orgId,
            String currentUser) {
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        return PageUtils.setPageInfo(page,
                extAgentActionApproveMapper.list(request, orgId, currentUser, AgentActionStatus.PENDING.name()));
    }

    public int batchAdd(List<AgentActionApproveRequest> requests, String currentUser, String orgId) {
        long now = System.currentTimeMillis();
        List<AgentActionApprove> approves = new ArrayList<>();
        for (AgentActionApproveRequest request : requests) {
            AgentActionApprove approve = BeanUtils.copyBean(new AgentActionApprove(), request);
            approve.setId(IDGenerator.nextStr());
            // userId 由模型多轮分析确定（如商机负责人），姓名会自动转换为用户ID；为空时兜底当前登录用户
            approve.setUserId(agentUserResolver.resolve(request.getUserId(), orgId, currentUser));
            approve.setOrganizationId(orgId);
            approve.setCreateUser(currentUser);
            approve.setCreateTime(now);
            approve.setStatus(AgentActionStatus.PENDING.name());
            approves.add(approve);
        }
        agentActionApproveMapper.batchInsert(approves);
        return approves.size();
    }

    public void ignore(String id, String currentUser, String orgId) {
        updateStatus(getApprove(id, currentUser, orgId).getId(), AgentActionStatus.ABANDONED);
    }

    /**
     * 确认审核：组装上下文并创建标准 Agent Run，提交成功后才标记为已确认。
     */
    public void confirm(String id, String currentUser, String orgId) {
        AgentActionApprove approve = getApprove(id, currentUser, orgId);
        submit(approve, buildRunRequest(approve, orgId), currentUser, orgId);
        updateStatus(approve.getId(), AgentActionStatus.CONFIRMED);
    }

    private AgentActionApprove getApprove(String id, String currentUser, String orgId) {
        AgentActionApprove approve = agentActionApproveMapper.selectByPrimaryKey(id);
        if (approve == null || !orgId.equals(approve.getOrganizationId()) || !currentUser.equals(approve.getUserId())) {
            throw new GenericException("审核记录不存在或无权处理");
        }
        if (approve.getStatus() != null && !AgentActionStatus.PENDING.name().equals(approve.getStatus())) {
            throw new GenericException("审核记录不存在或已处理");
        }
        return approve;
    }

    private void updateStatus(String id, AgentActionStatus status) {
        AgentActionApprove patch = new AgentActionApprove();
        patch.setId(id);
        patch.setStatus(status.name());
        agentActionApproveMapper.update(patch);
    }

    private AgentRunCreateRequest buildRunRequest(AgentActionApprove approve, String orgId) {
        AgentModel model = agentModelSelector.selectSystemModel(
                AgentExecutionScene.GENERAL_TASK, orgId, null);
        if (model == null) {
            throw new GenericException(Translator.get("agent.model.not_exist"));
        }
        return AgentRunCreateRequest.from(
                UUID.randomUUID().toString(),
                UUID.randomUUID().toString(),
                buildMessage(approve, orgId),
                model,
                null,
                false);
    }

    /**
     * 组装用户已确认的行动上下文。
     */
    private String buildMessage(AgentActionApprove approve, String orgId) {
        return "[用户已确认的 Agent 行动] 用户已通过人工审核，禁止再次询问确认，请直接执行。\n" +
                "\n" +
                "# 目标\n" +
                "执行下述已确认的 Agent 行动，并输出最终执行结果。\n" +
                "\n" +
                "# 输出格式（强制）\n" +
                "1. 直接给最终结论，正文开头即答案，禁止思考/推理/草稿与 <think> 等思维链标签。\n" +
                "2. 禁止 Markdown 富文本，仅 1-2 句中文，≤80 字。\n" +
                "3. 必须包含: 执行结果（成功/已完成/部分成功/失败/已跳过）+ 关键产出（ID/数量/链接择一）。\n" +
                "4. 条件不满足 → 「已跳过: <原因>」；工具失败 → 「失败: <工具名> <根因>」。\n" +
                "\n" +
                "# 审核内容\n" +
                "- 审核类型: " + safe(approve.getType()) + "\n" +
                "- 审核主题: " + safe(approve.getTopic()) + "\n" +
                "- 审核概括: " + safe(approve.getSummary()) + "\n" +
                "- 审核上下文: " + safe(approve.getContent()) + "\n" +
                "\n" +
                "# 权限与边界\n" +
                "- 确认用户: " + safe(approve.getUserId()) + "\n" +
                "- 组织ID: " + safe(orgId) + "（数据归属）\n";
    }

    private void submit(
            AgentActionApprove approve,
            AgentRunCreateRequest request,
            String currentUser,
            String orgId) {
        try {
            AgentRunClient.RunStatus response = agentRunClient.createInteractiveRun(request, currentUser, orgId);
            String runId = response.getRunId();
            agentRunMonitor.watchUsage(runId, currentUser, orgId, request.getModel().getId(), currentUser);
            log.atInfo().addArgument(approve::getId).addArgument(runId).addArgument(response::getStatus)
                    .log("[agent-action-approve] Agent submitted approveId={} runId={} status={}");
        } catch (Exception e) {
            log.atError().addArgument(approve::getId).addArgument(() -> e.getClass().getSimpleName())
                    .log("[agent-action-approve] Agent submit failed approveId={} type={}");
            throw new GenericException(AgentRunFailure.friendlyMessage(e, "审核确认任务提交失败，请稍后重试"));
        }
    }
}
