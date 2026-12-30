package cn.cordys.crm.agent.task.service;

import cn.cordys.common.uid.IDGenerator;
import cn.cordys.crm.agent.dto.AgentTaskNotifyRequest;
import cn.cordys.crm.system.constants.NotificationConstants;
import cn.cordys.crm.system.domain.Notification;
import cn.cordys.mybatis.BaseMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Agent 任务运行期站内消息通知服务 —— 直接落 {@code sys_notification} 表，
 * 供 {@code notify_user} MCP 工具使用。
 */
@Slf4j
@Service
@Transactional(rollbackFor = Exception.class)
public class AgentTaskNotifyService {

    @Resource
    private BaseMapper<Notification> notificationMapper;
    @Resource
    private AgentUserResolver agentUserResolver;

    public int batchSend(List<AgentTaskNotifyRequest> requests, String operatorId, String organizationId) {
        long now = System.currentTimeMillis();
        List<Notification> notifications = new ArrayList<>();
        for (AgentTaskNotifyRequest request : requests) {
            Notification notification = new Notification();
            notification.setId(IDGenerator.nextStr());
            notification.setType(NotificationConstants.Type.SYSTEM_NOTICE.name());
            // receiver 由模型多轮分析确定（如商机负责人），姓名会自动转换为用户ID；为空时兜底当前操作人
            notification.setReceiver(agentUserResolver.resolve(request.getReceiver(), organizationId, operatorId));
            String subject = StringUtils.defaultIfBlank(request.getSubject(), "Agent 任务通知");
            notification.setSubject(subject);
            // resource_name 为 NOT NULL：Agent 通知无固定关联资源，用标题兜底
            notification.setResourceName(subject);
            notification.setStatus(NotificationConstants.Status.UNREAD.name());
            notification.setOperator(operatorId);
            notification.setOperation("AGENT_TASK_NOTIFY");
            notification.setOrganizationId(organizationId);
            notification.setResourceType(NotificationConstants.Module.SYSTEM);
            notification.setContent(
                    StringUtils.defaultIfBlank(request.getContent(), subject).getBytes(StandardCharsets.UTF_8));
            notification.setCreateUser(operatorId);
            notification.setUpdateUser(operatorId);
            notification.setCreateTime(now);
            notification.setUpdateTime(now);
            notifications.add(notification);
        }
        notificationMapper.batchInsert(notifications);

        int count = notifications.size();
        log.info("[agent-task.notify] batch created count={} operator={}", count, operatorId);
        return count;
    }
}
