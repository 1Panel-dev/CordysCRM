package cn.cordys.crm.agent.controller;

import cn.cordys.common.response.handler.ResultHolder;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.agent.dto.AgentTaskNotifyRequest;
import cn.cordys.crm.agent.dto.AgentToolResult;
import cn.cordys.crm.agent.task.service.AgentTaskNotifyService;
import cn.cordys.security.SessionUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.extensions.Extension;
import io.swagger.v3.oas.annotations.extensions.ExtensionProperty;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Agent 任务站内消息通知接口（MCP 工具 agent_user_notify 回调），直接落 sys_notification 表，消息中心查询即可见，不依赖消息任务模板。
 */
@RestController
@RequestMapping("/agent-task-notify")
@Tag(name = "Agent 任务消息通知")
@RequiredArgsConstructor
public class AgentTaskNotifyController {

    private final AgentTaskNotifyService agentTaskNotifyService;

    @PostMapping("/send")
    @Operation(
            operationId = "agentNotifyUser",
            summary = "agent_user_notify：向指定用户发送站内通知",
            description = "任务执行完成后调用；入参为数组，一次可提交多条，每条对应一个目标用户。",
            extensions = @Extension(
                    name = "x-mcp",
                    properties = {
                            @ExtensionProperty(name = "enabled", value = "true", parseValue = true),
                            @ExtensionProperty(name = "name", value = "agent_user_notify")
                    }
            ))
    public ResultHolder batchSend(@RequestBody List<AgentTaskNotifyRequest> requests) {
        int count = agentTaskNotifyService.batchSend(requests,
                SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
        return AgentToolResult.success(count, "已发送 " + count + " 条站内通知").toResultHolder();
    }
}
