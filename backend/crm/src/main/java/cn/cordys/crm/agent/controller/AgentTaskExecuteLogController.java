package cn.cordys.crm.agent.controller;

import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.pager.Pager;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.agent.dto.AgentTaskExecuteLogQueryRequest;
import cn.cordys.crm.agent.dto.AgentTaskExecuteLogResponse;
import cn.cordys.crm.agent.task.service.AgentTaskExecuteLogService;
import cn.cordys.security.SessionUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.apache.shiro.authz.annotation.RequiresPermissions;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/agent-task/execution-record")
@Tag(name = "Agent任务执行记录")
@RequiredArgsConstructor
public class AgentTaskExecuteLogController {

    private final AgentTaskExecuteLogService agentTaskExecuteLogService;

    @PostMapping("/page")
    @Operation(operationId = "agentPageTaskExecutions", summary = "分页查询执行记录")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_READ)
    public Pager<List<AgentTaskExecuteLogResponse>> page(
            @Validated @RequestBody AgentTaskExecuteLogQueryRequest request) {
        return agentTaskExecuteLogService.page(request, OrganizationContext.getOrganizationId());
    }

    @PostMapping("/stop/{id}")
    @Operation(operationId = "agentStopTaskExecution", summary = "停止执行")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_UPDATE)
    public void stop(@PathVariable("id") String id) {
        agentTaskExecuteLogService.stop(id, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @DeleteMapping("/delete/{id}")
    @Operation(operationId = "agentDeleteTaskExecution", summary = "删除执行记录")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_DELETE)
    public void delete(@PathVariable("id") String id) {
        agentTaskExecuteLogService.delete(id, OrganizationContext.getOrganizationId());
    }
}
