package cn.cordys.common.schedule;

import cn.cordys.common.exception.GenericException;
import cn.cordys.crm.system.domain.Schedule;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.quartz.CronScheduleBuilder;
import org.quartz.CronTrigger;
import org.quartz.Job;
import org.quartz.JobBuilder;
import org.quartz.JobDataMap;
import org.quartz.JobDetail;
import org.quartz.JobKey;
import org.quartz.Scheduler;
import org.quartz.SchedulerException;
import org.quartz.Trigger;
import org.quartz.TriggerBuilder;
import org.quartz.TriggerKey;

/**
 * 定时任务管理器，用于管理调度任务的添加、修改、删除等操作。
 *
 * @since 1.0
 */
@Slf4j
public class ScheduleManager {

    @Resource
    private Scheduler scheduler;

    /**
     * 添加一个 Cron 表达式定时任务。
     *
     * @param jobKey     任务标识
     * @param triggerKey 触发器标识
     * @param jobClass   任务类
     * @param cron       Cron 表达式
     * @param jobDataMap 任务数据
     */
    public void addCronJob(JobKey jobKey, TriggerKey triggerKey, Class<? extends Job> jobClass, String cron,
            JobDataMap jobDataMap) {
        try {
            log.info("addCronJob: {},{}", triggerKey.getName(), triggerKey.getGroup());
            JobBuilder jobBuilder = JobBuilder.newJob(jobClass).withIdentity(jobKey);
            if (jobDataMap != null) {
                jobBuilder.usingJobData(jobDataMap);
            }

            TriggerBuilder<Trigger> triggerBuilder = TriggerBuilder.newTrigger();
            triggerBuilder.withIdentity(triggerKey);
            triggerBuilder.startNow();
            triggerBuilder.withSchedule(CronScheduleBuilder.cronSchedule(cron));
            CronTrigger trigger = (CronTrigger) triggerBuilder.build();
            scheduler.scheduleJob(jobBuilder.build(), trigger);
        } catch (Exception e) {
            log.error(e.getMessage(), e);
            throw new GenericException("定时任务配置异常: " + e.getMessage(), e);
        }
    }

    /**
     * 修改现有的 Cron 触发器的 Cron 表达式。
     *
     * @param triggerKey 触发器标识
     * @param cron       新的 Cron 表达式
     */
    public void modifyCronJobTime(TriggerKey triggerKey, String cron) {
        log.info("modifyCronJobTime: {}", triggerKey.getName() + "," + triggerKey.getGroup());
        try {
            CronTrigger trigger = (CronTrigger) scheduler.getTrigger(triggerKey);
            if (trigger == null) {
                return;
            }

            String oldTime = trigger.getCronExpression();
            if (!oldTime.equalsIgnoreCase(cron)) {
                // 修改触发器的 Cron 表达式
                TriggerBuilder<Trigger> triggerBuilder = TriggerBuilder.newTrigger();
                triggerBuilder.withIdentity(triggerKey);
                triggerBuilder.startNow();
                triggerBuilder.withSchedule(CronScheduleBuilder.cronSchedule(cron));
                trigger = (CronTrigger) triggerBuilder.build();
                scheduler.rescheduleJob(triggerKey, trigger);
            }
        } catch (Exception e) {
            throw new RuntimeException("修改 Cron 表达式失败", e);
        }
    }

    /**
     * 删除指定的任务和触发器。
     *
     * @param jobKey     任务标识
     * @param triggerKey 触发器标识
     */
    public void removeJob(JobKey jobKey, TriggerKey triggerKey) {
        try {
            log.info("RemoveJob: {},{}", jobKey.getName(), jobKey.getGroup());
            scheduler.pauseTrigger(triggerKey);
            scheduler.unscheduleJob(triggerKey);
            scheduler.deleteJob(jobKey);
        } catch (Exception e) {
            log.error("删除任务失败", e);
            throw new RuntimeException("删除任务失败", e);
        }
    }

    /**
     * 添加或更新 Cron 定时任务。
     * 如果触发器已存在，则修改其 Cron 表达式；否则，添加新的 Cron 定时任务。
     *
     * @param jobKey     任务标识
     * @param triggerKey 触发器标识
     * @param jobClass   任务类
     * @param cron       Cron 表达式
     * @param jobDataMap 任务数据
     * @throws SchedulerException 如果添加或更新任务失败
     */
    public void addOrUpdateCronJob(JobKey jobKey, TriggerKey triggerKey, Class<? extends Job> jobClass, String cron,
            JobDataMap jobDataMap) throws SchedulerException {
        log.info("AddOrUpdateCronJob: {}", jobKey.getName() + "," + triggerKey.getGroup());

        if (scheduler.checkExists(triggerKey)) {
            modifyCronJobTime(triggerKey, cron);
            // 触发器已存在时 modifyCronJobTime 仅更新 Cron，不会刷新 JobDataMap，
            // 会导致配置(如同步范围)修改后运行期仍沿用旧数据；这里同步刷新 Job 数据
            updateJobDataMap(jobKey, jobDataMap);
        } else {
            addCronJob(jobKey, triggerKey, jobClass, cron, jobDataMap);
        }
    }

    /**
     * 刷新已存在任务的 JobDataMap，使运行期读取到最新配置。
     */
    private void updateJobDataMap(JobKey jobKey, JobDataMap jobDataMap) throws SchedulerException {
        if (jobDataMap == null || !scheduler.checkExists(jobKey)) {
            return;
        }
        JobDetail jobDetail = scheduler.getJobDetail(jobKey);
        if (jobDetail == null) {
            return;
        }
        jobDetail.getJobDataMap().putAll(jobDataMap);
        scheduler.addJob(jobDetail, true, true);
    }

    /**
     * 获取默认的 JobDataMap，包含定时任务所需的基本信息。
     *
     * @param schedule   定时任务调度对象
     * @param expression Cron 或时间表达式
     * @param userId     执行任务的用户 ID
     * @return JobDataMap 对象
     */
    public JobDataMap getDefaultJobDataMap(Schedule schedule, String expression, String userId) {
        JobDataMap jobDataMap = new JobDataMap();
        jobDataMap.put("resourceId", schedule.getResourceId());
        jobDataMap.put("expression", expression);
        jobDataMap.put("userId", userId);
        jobDataMap.put("config", schedule.getConfig());
        jobDataMap.put("organizationId", schedule.getOrganizationId());
        jobDataMap.put("resourceType", schedule.getResourceType());
        return jobDataMap;
    }
}
