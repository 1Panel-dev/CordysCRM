package cn.cordys.crm.system.job;

import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.schedule.BaseScheduleJob;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.integration.sync.service.ThirdDepartmentService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.quartz.JobExecutionContext;
import org.quartz.JobKey;
import org.quartz.TriggerKey;
import tools.jackson.core.type.TypeReference;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Slf4j
public class SyncUserScheduleJob extends BaseScheduleJob {

    @Override
    protected void businessExecute(JobExecutionContext context) {
        ThirdDepartmentService thirdDepartmentService = CommonBeanFactory.getBean(ThirdDepartmentService.class);
        assert thirdDepartmentService != null;
        List<String> departmentIds;
        if (StringUtils.isNotBlank(context.getJobDetail().getJobDataMap().getString("config"))) {
            List<OptionDTO> optionDTOS = JSON.parseObject(context.getJobDetail().getJobDataMap().getString("config"),
                    new TypeReference<List<OptionDTO>>() {
                    });
            departmentIds = optionDTOS.stream().map(OptionDTO::getId).filter(Objects::nonNull).map(String::valueOf)
                    .toList();
        } else {
            departmentIds = null;
        }
        String orgId = context.getJobDetail().getJobDataMap().getString("organizationId");
        String resourceType = context.getJobDetail().getJobDataMap().getString("resourceType");
        log.info("同步组织架构任务开始执行. 部门ID：" + departmentIds.toString());
        // 定时任务在 Quartz 线程执行，无请求语言上下文，LocaleContextHolder 会落到 JVM 默认(通常为英文)，
        // 与后台同步保持一致，显式使用简体中文，避免操作日志记录成英文
        Locale locale = Locale.SIMPLIFIED_CHINESE;
        Thread.startVirtualThread(
                () -> thirdDepartmentService.syncUserAndDepartment(departmentIds, userId, orgId, resourceType, locale));
    }

    public static JobKey getJobKey(String key) {
        return new JobKey(key, SyncUserScheduleJob.class.getName());
    }

    public static TriggerKey getTriggerKey(String key) {
        return new TriggerKey(key, SyncUserScheduleJob.class.getName());
    }
}
