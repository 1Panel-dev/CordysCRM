package cn.cordys.crm.agent.task.job;

import cn.cordys.crm.agent.domain.AgentTask;
import cn.cordys.crm.agent.task.service.AgentTaskExecutor;
import cn.cordys.crm.agent.task.service.AgentTaskService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 系统内置事件扫描 Job：每天 01:00 扫描所有启用且 triggerType=event 的任务，逐条交给 AgentTaskExecutor。
 */
@Slf4j
@RequiredArgsConstructor
@Component("agentEventTriggerJob")
public class AgentEventTriggerJob {

    private final AgentTaskService agentTaskService;
    private final AgentTaskExecutor agentTaskExecutor;

    /**
     * Quartz 入口（由 AgentEventTriggerBootstrap 通过 JobDataMap 反射调用）。
     */
    public void scan() {
        List<AgentTask> tasks = agentTaskService.listEnabledEventTasks();
        if (tasks.isEmpty()) {
            log.info("[agent-task.event-scan] no enabled event tasks");
            return;
        }
        String reason = "系统内置定时任务每天执行一次";
        log.atInfo().addArgument(tasks::size).log("[agent-task.event-scan] dispatching {} event task(s)");
        for (AgentTask task : tasks) {
            try {
                agentTaskExecutor.execute(task, reason);
            } catch (Exception e) {
                // 单条失败不影响其它任务
                log.atError().addArgument(task::getId).addArgument(() -> e.getClass().getSimpleName())
                        .log("[agent-task.event-scan] execute failed taskId={} type={}");
            }
        }
    }
}
