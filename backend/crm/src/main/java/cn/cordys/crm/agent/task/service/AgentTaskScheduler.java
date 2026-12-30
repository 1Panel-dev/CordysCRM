package cn.cordys.crm.agent.task.service;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.agent.domain.AgentTask;
import cn.cordys.quartz.config.ClusterQuartzJobBean;
import cn.cordys.quartz.service.QuartzManageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.quartz.CronExpression;
import org.quartz.CronScheduleBuilder;
import org.quartz.JobBuilder;
import org.quartz.JobDataMap;
import org.quartz.JobDetail;
import org.quartz.JobKey;
import org.quartz.Trigger;
import org.quartz.TriggerBuilder;
import org.quartz.TriggerKey;
import org.springframework.stereotype.Service;

import java.text.ParseException;

import static cn.cordys.crm.agent.task.service.AgentTaskService.TRIGGER_TYPE_CRON;

/**
 * Agent 全局任务 Quartz 调度管理：以 taskId 为 JobKey/TriggerKey，对外仅暴露 schedule（启用/重建）与 unschedule（彻底删除），
 * 保证每次变更后跑起来的就是最新上下文。
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class AgentTaskScheduler {

    public static final String JOB_GROUP = "AGENT_TASK";
    public static final String RUNNER_BEAN_NAME = "agentTaskRunner";
    public static final String RUNNER_METHOD = "run";

    private final QuartzManageService quartzManageService;

    private static JobKey jobKey(String taskId) {
        return JobKey.jobKey(taskId, JOB_GROUP);
    }

    private static TriggerKey triggerKey(String taskId) {
        return TriggerKey.triggerKey(taskId, JOB_GROUP);
    }

    /**
     * ClusterQuartzJobBean 通过反射 {@code targetObject.targetMethod(params)} 调业务方法，
     * params 既用于 {@code Class.getMethod} 推参数类型，也用于 {@code Method.invoke} 传实参。
     * 漏传 params 会让反射退化成"无参"查找，命中不到 {@code run(String)} 签名，
     * 抛 NoSuchMethodException 后被外层 catch 吞掉，Quartz 端只看到 fire 成功、AgentTaskRunner 永远进不去。
     */
    private static JobDataMap runnerDataMap(String taskId) {
        JobDataMap dataMap = new JobDataMap();
        dataMap.put("targetObject", RUNNER_BEAN_NAME);
        dataMap.put("targetMethod", RUNNER_METHOD);
        dataMap.put("params", new Object[]{taskId});
        return dataMap;
    }

    /**
     * 原地更新 trigger（保留 JobKey），用于 cron 启用 → cron 启用的更新场景；trigger 丢失时降级为 schedule。
     */
    public void reload(AgentTask task, String cron) {
        if (!TRIGGER_TYPE_CRON.equals(task.getTriggerType()) || !task.isEnable()) {
            return;
        }
        String taskId = task.getId();
        TriggerKey triggerKey = triggerKey(taskId);
        try {
            // 先用 Quartz 自己的解析器预检，cron 非法时单独抛 cron_invalid，避免被笼统吞成 schedule_failed
            new CronExpression(cron);
        } catch (ParseException e) {
            log.atError().addArgument(taskId).addArgument(() -> e.getClass().getSimpleName())
                    .log("[agent-task.scheduler] invalid cron taskId={} type={}");
            throw new GenericException(Translator.getWithArgs("agent.task.cron_invalid", cron));
        }
        try {
            if (quartzManageService.checkExists(triggerKey)) {
                Trigger trigger = TriggerBuilder.newTrigger()
                        .withIdentity(triggerKey)
                        .withSchedule(CronScheduleBuilder.cronSchedule(cron))
                        .build();
                quartzManageService.rescheduleJob(triggerKey, trigger);
                log.info("[agent-task.scheduler] reloaded taskId={} cron={}", taskId, cron);
                return;
            }
            // Trigger 丢失，schedule 新建
            schedule(task, cron);
        } catch (Exception e) {
            log.atError().addArgument(taskId).addArgument(() -> e.getClass().getSimpleName())
                    .log("[agent-task.scheduler] reload failed taskId={} type={}");
            throw new GenericException(Translator.get("agent.task.schedule_failed"));
        }
    }

    /**
     * 启动 cron 调度（非 cron / 禁用直接跳过）。不检查是否存在，要求调用方先 unschedule 释放 JobKey。
     */
    public void schedule(AgentTask task, String cron) {
        if (!TRIGGER_TYPE_CRON.equals(task.getTriggerType()) || !task.isEnable()) {
            return;
        }
        String taskId = task.getId();
        JobKey jobKey = jobKey(taskId);
        try {
            // 先用 Quartz 自己的解析器预检，cron 非法时单独抛 cron_invalid，避免被笼统吞成 schedule_failed
            new CronExpression(cron);
            JobDetail jobDetail = JobBuilder.newJob(ClusterQuartzJobBean.class)
                    .withIdentity(jobKey)
                    .storeDurably(true)
                    .usingJobData(runnerDataMap(taskId))
                    .build();
            Trigger trigger = TriggerBuilder.newTrigger()
                    .withIdentity(triggerKey(taskId))
                    .withSchedule(CronScheduleBuilder.cronSchedule(cron))
                    .build();
            quartzManageService.addJob(jobDetail, trigger);
            log.info("[agent-task.scheduler] scheduled taskId={} cron={}", taskId, cron);
        } catch (ParseException e) {
            log.atError().addArgument(taskId).addArgument(() -> e.getClass().getSimpleName())
                    .log("[agent-task.scheduler] invalid cron taskId={} type={}");
            throw new GenericException(Translator.getWithArgs("agent.task.cron_invalid", cron));
        } catch (Exception e) {
            log.atError().addArgument(taskId).addArgument(() -> e.getClass().getSimpleName())
                    .log("[agent-task.scheduler] schedule failed taskId={} type={}");
            throw new GenericException(Translator.get("agent.task.schedule_failed"));
        }
    }

    /**
     * 彻底删除调度。异常不再吞 —— 由 {@code @Transactional} 负责回滚 DB 侧。
     * 旧版吞异常的版本会导致 {@code delete} 时 Quartz 这边失败 DB 那边照样删，残留孤儿 JobDetail / Trigger。
     */
    public void unschedule(String taskId) {
        JobKey jobKey = jobKey(taskId);
        try {
            if (quartzManageService.checkExists(jobKey)) {
                quartzManageService.deleteJob(jobKey);
                log.info("[agent-task.scheduler] unscheduled taskId={}", taskId);
            }
        } catch (Exception e) {
            // 检查/删除失败往上抛，@Transactional 接手回滚；不再静默吞掉导致 Quartz 与 DB 脱钩
            log.atError().addArgument(taskId).addArgument(() -> e.getClass().getSimpleName())
                    .log("[agent-task.scheduler] unschedule failed taskId={} type={}");
            throw new GenericException(Translator.get("agent.task.schedule_failed"));
        }
    }
}
