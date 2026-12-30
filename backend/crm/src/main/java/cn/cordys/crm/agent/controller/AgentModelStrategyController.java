package cn.cordys.crm.agent.controller;

import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.agent.dto.AgentModelStrategyRequest;
import cn.cordys.crm.agent.dto.AgentModelStrategyResponse;
import cn.cordys.crm.agent.service.AgentModelStrategyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.apache.shiro.authz.annotation.RequiresPermissions;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Agent模型策略配置")
@RestController
@RequestMapping("/agent-model-strategy")
@RequiredArgsConstructor
public class AgentModelStrategyController {

    private final AgentModelStrategyService agentModelStrategyService;

    @GetMapping("/get")
    @Operation(operationId = "agentGetModelStrategy", summary = "查询模型策略")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_READ)
    public AgentModelStrategyResponse get() {
        return agentModelStrategyService.get(OrganizationContext.getOrganizationId());
    }

    @PostMapping({"/update", "/config"})
    @Operation(operationId = "agentUpdateModelStrategy", summary = "更新模型策略")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_UPDATE)
    public void update(@Validated @RequestBody AgentModelStrategyRequest request) {
        agentModelStrategyService.update(request, OrganizationContext.getOrganizationId());
    }
}
