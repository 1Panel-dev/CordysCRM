package cn.cordys.crm.agent.task.job;

import cn.cordys.crm.agent.domain.AgentTask;
import cn.cordys.crm.agent.task.service.AgentTaskExecutor;
import cn.cordys.crm.agent.task.service.AgentTaskService;
import cn.cordys.mybatis.BaseMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * 全局任务 Quartz Job 入口（bean 名 agentTaskRunner）；执行逻辑统一收口到 AgentTaskExecutor。
 */
@Slf4j
@Component("agentTaskRunner")
public class AgentTaskRunner {

    @Resource
    private BaseMapper<AgentTask> agentTaskMapper;
    @Resource
    private AgentTaskExecutor agentTaskExecutor;

    public void run(String taskId) {
        AgentTask task = agentTaskMapper.selectByPrimaryKey(taskId);
        if (task == null) {
            log.warn("[agent-task.runner] task not found taskId={}", taskId);
            return;
        }
        String triggerType = task.getTriggerType();
        if (!task.isEnable() || !AgentTaskService.TRIGGER_TYPE_CRON.equals(triggerType)) {
            log.info("[agent-task.runner] task no longer scheduled taskId={}", taskId);
            return;
        }
        log.info("[agent-task.runner] triggered taskId={} triggerType={}", taskId, triggerType);
        String reason = Objects.requireNonNullElse(task.getExecutionCondition(), "");
        try {
            agentTaskExecutor.execute(task, reason);
        } catch (Exception e) {
            log.atError().addArgument(taskId).addArgument(() -> e.getClass().getSimpleName())
                    .log("[agent-task.runner] execute failed taskId={} type={}");
        }
    }
}
