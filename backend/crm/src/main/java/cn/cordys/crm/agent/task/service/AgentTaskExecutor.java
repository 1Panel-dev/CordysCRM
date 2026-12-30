package cn.cordys.crm.agent.task.service;

import cn.cordys.common.uid.IDGenerator;
import cn.cordys.crm.agent.client.AgentRunClient;
import cn.cordys.crm.agent.client.AgentRunFailure;
import cn.cordys.crm.agent.constants.AgentExecutionScene;
import cn.cordys.crm.agent.constants.AgentTaskExecuteStatus;
import cn.cordys.crm.agent.domain.AgentModel;
import cn.cordys.crm.agent.domain.AgentTask;
import cn.cordys.crm.agent.domain.AgentTaskExecuteLog;
import cn.cordys.crm.agent.dto.AgentRunCreateRequest;
import cn.cordys.crm.agent.service.AgentModelSelector;
import cn.cordys.mybatis.BaseMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.UUID;

/**
 * Agent 全局任务统一执行器:cron 任务由 AgentTaskRunner 触发,事件任务由 AgentEventTriggerJob 触发,
 * 最终在此组装上下文并提交到 Agent v1 Run 异步执行。
 */
@Slf4j
@Component
public class AgentTaskExecutor {

    @Resource
    private AgentModelSelector agentModelSelector;
    @Resource
    private AgentRunClient agentRunClient;
    @Resource
    private AgentRunMonitor agentRunMonitor;
    @Resource
    private BaseMapper<AgentTaskExecuteLog> agentTaskExecuteLogMapper;

    /**
     * 按确认级别返回一行行为指引,未知值按 ask 最严兜底。
     */
    private static String confirmationLevelGuide(String level) {
        if ("ask".equals(level)) {
            return "  说明: ask=先核实审核人(姓名或ID均可,禁止编造),再批量调 agent_approval_request 提交,任务即结束(不等审批);按工具返回报告待确认记录数，不得宣称业务已完成,无法确定审核人则「已跳过: 无法确定审核人」。\n";
        }
        if ("auto".equals(level)) {
            return "  说明: auto=仅在工具协议与当前权限允许时执行，所有要求确认、审批和复核的操作仍按协议处理。\n";
        }
        if ("only-analysis".equals(level)) {
            return "  说明: only-analysis=只读分析,禁止写入业务数据;核实通知人后批量调 agent_user_notify 推送,任务即结束;成功总结「已完成: 已发送 N 条站内通知」,无法确定通知人则「已跳过: 无法确定通知人」。\n";
        }
        return "  说明: 未知级别按 ask 处理:核实审核人后调 agent_approval_request 推送人工确认记录。\n";
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() > max ? s.substring(0, max) : s;
    }

    /**
     * 执行单条任务：创建标准 Run、写执行日志并监听终态。
     */
    public void execute(AgentTask task, String reason) {
        // 任务编辑或启用后由最后确认人执行，历史任务缺更新人时才使用创建人。
        String userId = StringUtils.defaultIfBlank(task.getUpdateUser(), task.getCreateUser());
        String orgId = task.getOrganizationId();
        if (StringUtils.isAnyBlank(userId, orgId)) {
            log.atWarn().addArgument(task::getId).log("[agent-task.executor] missing execution identity taskId={}");
            return;
        }
        long start = System.currentTimeMillis();
        AgentRunCreateRequest request = buildRequest(task, reason);
        AgentRunClient.RunStatus response;
        try {
            response = agentRunClient.createBackgroundRun(request, userId, orgId);
        } catch (InterruptedException e) {
            try {
                recordSubmitFailure(task, reason, start, e);
            } finally {
                // 先保存待核实记录，避免中断标志影响数据库操作，退出时必须恢复。
                Thread.currentThread().interrupt();
            }
            return;
        } catch (IOException e) {
            recordSubmitFailure(task, reason, start, e);
            return;
        }
        String runId = response.getRunId();
        String modelId = request.getModel().getId();
        log.atInfo().addArgument(task::getId).addArgument(runId).addArgument(response::getStatus).addArgument(modelId)
                .log("[agent-task.executor] Agent submitted taskId={} runId={} status={} model={}");
        saveLog(task, reason, start, runId);
        agentRunMonitor.watchTask(runId, userId, orgId, modelId);
    }

    private void recordSubmitFailure(AgentTask task, String reason, long start, Exception failure) {
        log.atWarn().addArgument(task::getId).addArgument(() -> failure.getClass().getSimpleName())
                .log("[agent-task.executor] Agent submit failed taskId={} type={}");
        // 明确拒绝（包括本地无密钥）没有运行。网络中断时可能已受理，保留待核实记录。
        if (!AgentRunFailure.isCreateRejected(failure)) {
            saveLog(task, reason, start, "");
        }
    }

    private AgentRunCreateRequest buildRequest(AgentTask task, String reason) {
        // 三级解析：任务配置的适用模型 -> 模型策略 GENERAL_TASK -> 兜底启用模型。
        AgentModel model = agentModelSelector.selectSystemModel(
                AgentExecutionScene.GENERAL_TASK, task.getOrganizationId(), task.getApplicableModel());
        return AgentRunCreateRequest.from(
                UUID.randomUUID().toString(),
                UUID.randomUUID().toString(),
                buildMessage(task, reason),
                model,
                null,
                false);
    }

    /**
     * 拼装任务上下文,作为模型输入 message(精简版,效果优先:保留输出格式约束与执行边界,
     * 去除冗余解释以节省 token)。
     * <p>输出格式约束:要求 LLM 只输出 1-2 句中文总结,禁止思考过程、{@code <think>...</think>}
     * 类思维链标签与 Markdown 富文本,便于 {@code AgentTaskExecuteLog.result} 结构化落库。</p>
     */
    private String buildMessage(AgentTask task, String reason) {
        return "[系统调度全局任务] CRM 后台自动派发,非用户对话,无需寒暄。\n" +
                "\n" +
                "# 输出格式(强制)\n" +
                "1. 直接给最终结论,正文开头即答案,禁止思考/推理/草稿与 <think> 等思维链标签。\n" +
                "2. 禁止 Markdown 富文本,仅 1-2 句中文,≤80 字。\n" +
                "3. 必须包含: 执行结果(成功/已完成/部分成功/失败/已跳过) + 关键产出(ID/数量/链接择一)。\n" +
                "4. 仅独立回读核验后可报告写入完成。已提交但未核验、待确认、审批中或部分失败时须逐项如实说明。\n" +
                "5. 条件不满足 → 「已跳过: <原因>」;工具失败 → 「失败: <工具名> <根因>」。\n" +
                "\n" +
                "# 任务\n" +
                "- 名称: " + safe(task.getName()) + " | 触发: " + safe(task.getTriggerType())
                + "(cron/event/manual)| 原因: " + safe(reason) + "\n" +
                "- 执行条件: " + safe(task.getExecutionCondition()) + "(不满足则跳过)\n" +
                "- 执行动作: " + safe(task.getExecutionAction()) + "\n" +
                "\n" +
                "# 权限与边界\n" +
                "- 确认级别: " + safe(task.getConfirmationLevel()) + "\n" +
                confirmationLevelGuide(task.getConfirmationLevel()) +
                "- 组织ID: " + safe(task.getOrganizationId()) + "(数据归属)\n";
    }

    private void saveLog(AgentTask task, String reason, long start, String runId) {
        try {
            AgentTaskExecuteLog record = new AgentTaskExecuteLog();
            record.setId(IDGenerator.nextStr());
            record.setTaskId(task.getId());
            record.setTaskName(task.getName());
            record.setOrganizationId(task.getOrganizationId());
            record.setRunId(runId);
            record.setExecuteTime(start);
            record.setExecuteReason(truncate(reason, 500));
            record.setStatus(AgentTaskExecuteStatus.RUNNING.name());
            agentTaskExecuteLogMapper.insert(record);
        } catch (Exception e) {
            // 日志写失败不应影响任务执行
            log.atError().addArgument(task::getId).addArgument(() -> e.getClass().getSimpleName())
                    .log("[agent-task.executor] save execute log failed taskId={} type={}");
        }
    }

}
