package cn.cordys.crm.agent.controller;

import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.groups.Updated;
import cn.cordys.common.pager.Pager;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.agent.constants.AgentModelScopeConstants;
import cn.cordys.crm.agent.dto.AgentModelDetailResponse;
import cn.cordys.crm.agent.dto.AgentModelPageRequest;
import cn.cordys.crm.agent.dto.AgentModelRequest;
import cn.cordys.crm.agent.dto.AgentModelResponse;
import cn.cordys.crm.agent.dto.AgentStatusRequest;
import cn.cordys.crm.agent.service.AgentModelService;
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
@RequestMapping("/agent-model")
@Tag(name = "系统模型配置")
@RequiredArgsConstructor
public class AgentSystemModelController {

    private final AgentModelService agentModelService;

    @PostMapping("/page")
    @Operation(operationId = "agentPageSystemModels", summary = "分页查询系统模型列表")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_READ)
    public Pager<List<AgentModelResponse>> page(@Validated @RequestBody AgentModelPageRequest request) {
        return agentModelService.page(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId(),
                AgentModelScopeConstants.SYSTEM);
    }

    @GetMapping("/options")
    @Operation(operationId = "agentListSystemModelOptions", summary = "查询可用系统模型选项")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_READ)
    public List<OptionDTO> options() {
        return agentModelService.listEnabledModels(OrganizationContext.getOrganizationId());
    }

    @GetMapping("/get/{id}")
    @Operation(operationId = "agentGetSystemModel", summary = "获取系统模型详情")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_READ)
    public AgentModelDetailResponse get(@PathVariable("id") String id) {
        return agentModelService.getDetail(id, SessionUtils.getUserId(), OrganizationContext.getOrganizationId(),
                AgentModelScopeConstants.SYSTEM);
    }

    @PostMapping("/add")
    @Operation(operationId = "agentAddSystemModel", summary = "添加系统模型")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_ADD)
    public void add(@Validated @RequestBody AgentModelRequest request) {
        agentModelService.add(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId(),
                AgentModelScopeConstants.SYSTEM);
    }

    @PostMapping("/update")
    @Operation(operationId = "agentUpdateSystemModel", summary = "修改系统模型")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_UPDATE)
    public void update(@Validated({Default.class, Updated.class}) @RequestBody AgentModelRequest request) {
        agentModelService.update(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId(),
                AgentModelScopeConstants.SYSTEM);
    }

    @DeleteMapping("/delete/{id}")
    @Operation(operationId = "agentDeleteSystemModel", summary = "删除系统模型")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_DELETE)
    public void delete(@PathVariable("id") String id) {
        agentModelService.delete(id, SessionUtils.getUserId(), OrganizationContext.getOrganizationId(),
                AgentModelScopeConstants.SYSTEM);
    }

    @PutMapping("/status/{id}")
    @Operation(operationId = "agentSetSystemModelEnabled", summary = "启用/禁用系统模型")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_UPDATE)
    public void setEnabled(@PathVariable("id") String id, @Validated @RequestBody AgentStatusRequest request) {
        agentModelService.setEnabled(id, request.enable(), SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(),
                AgentModelScopeConstants.SYSTEM);
    }
}
