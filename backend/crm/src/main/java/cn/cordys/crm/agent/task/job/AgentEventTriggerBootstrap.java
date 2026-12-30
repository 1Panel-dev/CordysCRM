package cn.cordys.crm.agent.task.job;

import cn.cordys.crm.agent.task.service.AgentTaskScheduler;
import cn.cordys.quartz.config.ClusterQuartzJobBean;
import cn.cordys.quartz.service.QuartzManageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.quartz.CronScheduleBuilder;
import org.quartz.JobBuilder;
import org.quartz.JobDataMap;
import org.quartz.JobDetail;
import org.quartz.JobKey;
import org.quartz.Trigger;
import org.quartz.TriggerBuilder;
import org.quartz.TriggerKey;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 系统内置事件扫描任务的启动器：注册 Quartz Job 每天 01:00 触发 AgentEventTriggerJob.scan()，即 1+N 中的 "1"。
 */
@Slf4j
@RequiredArgsConstructor
@Component
@Order(0)
@ConditionalOnProperty(name = "agent.event-trigger.scan.enabled", havingValue = "true")
public class AgentEventTriggerBootstrap implements ApplicationRunner {

    public static final String SYSTEM_JOB_NAME = "AGENT_EVENT_SCAN";
    /**
     * Quartz cron：每天 01:00（6 字段：秒 分 时 日 月 周）。
     */
    public static final String SYSTEM_CRON = "0 0 1 * * ?";

    private final QuartzManageService quartzManageService;

    @Override
    public void run(ApplicationArguments args) {
        try {
            JobKey jobKey = JobKey.jobKey(SYSTEM_JOB_NAME, AgentTaskScheduler.JOB_GROUP);
            JobDataMap dataMap = new JobDataMap();
            dataMap.put("targetObject", "agentEventTriggerJob");
            dataMap.put("targetMethod", "scan");

            JobDetail jobDetail = JobBuilder.newJob(ClusterQuartzJobBean.class)
                    .withIdentity(jobKey)
                    .storeDurably(true)
                    .usingJobData(dataMap)
                    .build();
            Trigger trigger = TriggerBuilder.newTrigger()
                    .withIdentity(TriggerKey.triggerKey(SYSTEM_JOB_NAME, AgentTaskScheduler.JOB_GROUP))
                    .withSchedule(CronScheduleBuilder.cronSchedule(SYSTEM_CRON))
                    .build();
            quartzManageService.addJob(jobDetail, trigger);
            log.info("[agent-task.event-scan] registered system cron={}", SYSTEM_CRON);
        } catch (Exception e) {
            // 系统内置任务注册失败不应阻塞应用启动
            log.error("[agent-task.event-scan] register failed", e);
        }
    }
}
