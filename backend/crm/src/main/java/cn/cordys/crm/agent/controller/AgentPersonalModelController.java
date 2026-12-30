package cn.cordys.crm.agent.controller;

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
@RequestMapping({"/agent-personal-model", "/user-model"})
@Tag(name = "个人模型配置")
@RequiredArgsConstructor
public class AgentPersonalModelController {

    private final AgentModelService agentModelService;

    @PostMapping("/page")
    @Operation(operationId = "agentPagePersonalModels", summary = "分页查询个人模型列表")
    public Pager<List<AgentModelResponse>> page(@Validated @RequestBody AgentModelPageRequest request) {
        return agentModelService.page(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId(),
                AgentModelScopeConstants.USER);
    }

    @GetMapping("/get/{id}")
    @Operation(operationId = "agentGetPersonalModel", summary = "获取个人模型详情")
    public AgentModelDetailResponse get(@PathVariable("id") String id) {
        return agentModelService.getDetail(id, SessionUtils.getUserId(), OrganizationContext.getOrganizationId(),
                AgentModelScopeConstants.USER);
    }

    @PostMapping("/add")
    @Operation(operationId = "agentAddPersonalModel", summary = "添加个人模型")
    public void add(@Validated @RequestBody AgentModelRequest request) {
        agentModelService.add(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId(),
                AgentModelScopeConstants.USER);
    }

    @PostMapping("/update")
    @Operation(operationId = "agentUpdatePersonalModel", summary = "修改个人模型")
    public void update(@Validated({Default.class, Updated.class}) @RequestBody AgentModelRequest request) {
        agentModelService.update(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId(),
                AgentModelScopeConstants.USER);
    }

    @DeleteMapping("/delete/{id}")
    @Operation(operationId = "agentDeletePersonalModel", summary = "删除个人模型")
    public void delete(@PathVariable("id") String id) {
        agentModelService.delete(id, SessionUtils.getUserId(), OrganizationContext.getOrganizationId(),
                AgentModelScopeConstants.USER);
    }

    @PutMapping("/status/{id}")
    @Operation(operationId = "agentSetPersonalModelEnabled", summary = "启用/禁用个人模型")
    public void setEnabled(@PathVariable("id") String id, @Validated @RequestBody AgentStatusRequest request) {
        agentModelService.setEnabled(id, request.enable(), SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(),
                AgentModelScopeConstants.USER);
    }
}
