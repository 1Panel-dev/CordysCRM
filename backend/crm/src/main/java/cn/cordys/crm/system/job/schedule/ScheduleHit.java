package cn.cordys.crm.system.job.schedule;

import java.util.Map;

/**
 * 定时提醒命中记录（用于组装通知）
 *
 * @param id           业务资源id
 * @param resourceName 展示名称（合同/报价/回款/跟进计划对应的客户名或父对象名，沿用旧提醒约定）
 * @param owner        负责人id（用于 OWNER/SUPERVISOR 接收人解析）
 * @param createUser   创建人id（作为通知操作人）
 * @param dueTime      到期时间戳(毫秒)
 * @param fieldValues  记录的字段值(fieldId -> value)，供成员字段接收人取人
 * @param fieldLabel   提醒锚点字段的显示名称(如 结束时间/有效期)，供模板 ${fieldId} 渲染
 */
public record ScheduleHit(String id, String resourceName, String owner, String createUser, long dueTime,
        Map<String, Object> fieldValues, String fieldLabel) {
}
