package cn.cordys.crm.agent.controller;

import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.groups.Updated;
import cn.cordys.common.pager.Pager;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.agent.domain.AgentTask;
import cn.cordys.crm.agent.dto.AgentStatusRequest;
import cn.cordys.crm.agent.dto.AgentTaskQueryRequest;
import cn.cordys.crm.agent.dto.AgentTaskRequest;
import cn.cordys.crm.agent.task.service.AgentTaskService;
import cn.cordys.security.SessionUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.groups.Default;
import lombok.RequiredArgsConstructor;
import org.apache.shiro.authz.annotation.RequiresPermissions;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/agent-task")
@Tag(name = "Agent任务配置")
@RequiredArgsConstructor
public class AgentTaskController {

    private final AgentTaskService agentTaskService;

    @PostMapping("/page")
    @Operation(operationId = "agentPageTasks", summary = "分页查询任务列表")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_READ)
    public Pager<List<AgentTask>> page(@Validated @RequestBody AgentTaskQueryRequest request) {
        return agentTaskService.page(request, OrganizationContext.getOrganizationId());
    }

    @GetMapping("/get/{id}")
    @Operation(operationId = "agentGetTask", summary = "获取任务详情")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_READ)
    public AgentTask get(@PathVariable("id") String id) {
        return agentTaskService.get(id, OrganizationContext.getOrganizationId());
    }

    @PostMapping("/add")
    @Operation(operationId = "agentAddTask", summary = "添加任务")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_ADD)
    public void add(@Validated @RequestBody AgentTaskRequest request) {
        agentTaskService.add(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/update")
    @Operation(operationId = "agentUpdateTask", summary = "修改任务")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_UPDATE)
    public void update(@Validated({Default.class, Updated.class}) @RequestBody AgentTaskRequest request) {
        agentTaskService.update(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @DeleteMapping("/delete/{id}")
    @Operation(operationId = "agentDeleteTask", summary = "删除任务")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_DELETE)
    public void delete(@PathVariable("id") String id) {
        agentTaskService.delete(id, OrganizationContext.getOrganizationId());
    }

    @PutMapping("/status/{id}")
    @Operation(operationId = "agentSetTaskEnabled", summary = "启用/禁用任务")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_UPDATE)
    public void setEnabled(@PathVariable("id") String id, @Validated @RequestBody AgentStatusRequest request) {
        agentTaskService.setEnabled(id, request.enable(), SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }
}
