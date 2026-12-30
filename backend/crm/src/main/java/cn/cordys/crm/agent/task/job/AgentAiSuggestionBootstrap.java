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
 * 系统内置 AI 行动建议发现任务的启动器：注册 Quartz Job 凌晨一点扫描 AgentAiSuggestionJob.scan()。
 */
@Slf4j
@RequiredArgsConstructor
@Component
@Order(0)
@ConditionalOnProperty(name = "agent.ai-suggestion.scan.enabled", havingValue = "true")
public class AgentAiSuggestionBootstrap implements ApplicationRunner {

    public static final String SYSTEM_JOB_NAME = "AGENT_AI_SUGGESTION_SCAN";

    public static final String SYSTEM_CRON = "0 0 1 * * ?";

    private final QuartzManageService quartzManageService;

    @Override
    public void run(ApplicationArguments args) {
        try {
            JobKey jobKey = JobKey.jobKey(SYSTEM_JOB_NAME, AgentTaskScheduler.JOB_GROUP);
            TriggerKey triggerKey = TriggerKey.triggerKey(SYSTEM_JOB_NAME, AgentTaskScheduler.JOB_GROUP);
            JobDataMap dataMap = new JobDataMap();
            dataMap.put("targetObject", "agentAiSuggestionJob");
            dataMap.put("targetMethod", "scan");

            JobDetail jobDetail = JobBuilder.newJob(ClusterQuartzJobBean.class)
                    .withIdentity(jobKey)
                    .storeDurably(true)
                    .usingJobData(dataMap)
                    .build();
            Trigger trigger = TriggerBuilder.newTrigger()
                    .withIdentity(triggerKey)
                    .withSchedule(CronScheduleBuilder.cronSchedule(SYSTEM_CRON))
                    .build();
            if (quartzManageService.checkExists(triggerKey)) {
                // Job 已存在（如上次启动已注册）：先删后建，确保 JobDetail（含 JobDataMap）与 Trigger
                // 都重建为最新配置，避免 addJob 抛 duplicate 异常。
                quartzManageService.deleteJob(jobKey);
            }
            quartzManageService.addJob(jobDetail, trigger);
        } catch (Exception e) {
            // 系统内置任务注册失败不应阻塞应用启动
            log.error("[agent-ai-suggestion] register failed", e);
        }
    }
}
