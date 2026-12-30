package cn.cordys.crm.agent.controller;

import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.pager.Pager;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.agent.dto.AgentTermDiscoveryAdoptRequest;
import cn.cordys.crm.agent.dto.AgentTermDiscoveryBatchSaveRequest;
import cn.cordys.crm.agent.dto.AgentTermDiscoveryQueryRequest;
import cn.cordys.crm.agent.dto.AgentTermDiscoveryResponse;
import cn.cordys.crm.agent.dto.AgentToolResult;
import cn.cordys.crm.agent.service.AgentTermDiscoveryService;
import cn.cordys.security.SessionUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.extensions.Extension;
import io.swagger.v3.oas.annotations.extensions.ExtensionProperty;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.apache.shiro.authz.annotation.RequiresPermissions;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "Agent术语发现")
@RestController
@RequestMapping("/agent-term-discovery")
@RequiredArgsConstructor
public class AgentTermDiscoveryController {

    private final AgentTermDiscoveryService agentTermDiscoveryService;

    @PostMapping("/page")
    @Operation(operationId = "agentPageTermDiscoveries", summary = "分页查询术语发现")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_READ)
    public Pager<List<AgentTermDiscoveryResponse>> page(
            @Validated @RequestBody AgentTermDiscoveryQueryRequest request) {
        return agentTermDiscoveryService.page(request, OrganizationContext.getOrganizationId());
    }

    @PostMapping("/batch-save")
    @Operation(
            operationId = "agentTermDiscoverySave",
            summary = "terminology_candidate_upsert：批量保存对话中发现的新术语",
            description = "对话或任务执行中发现系统未收录的术语时调用；一次可提交多条，服务端在当前组织内按 freeTerm 去重并跳过已存在记录。",
            extensions = @Extension(
                    name = "x-mcp",
                    properties = {
                            @ExtensionProperty(name = "enabled", value = "true", parseValue = true),
                            @ExtensionProperty(name = "name", value = "terminology_candidate_upsert")
                    }
            ))
    public AgentToolResult batchSave(@Validated @RequestBody AgentTermDiscoveryBatchSaveRequest request) {
        int count = agentTermDiscoveryService.batchSave(request, OrganizationContext.getOrganizationId());
        return AgentToolResult.success(count, "已保存 " + count + " 条术语发现");
    }

    @PostMapping("/adopt")
    @Operation(operationId = "agentAdoptTermDiscovery", summary = "采纳")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_ADD)
    public void adopt(@Validated @RequestBody AgentTermDiscoveryAdoptRequest request) {
        agentTermDiscoveryService.adopt(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/ignore/{id}")
    @Operation(operationId = "agentIgnoreTermDiscovery", summary = "忽略并删除术语发现记录", extensions = @Extension(name = "x-mcp",
            properties = @ExtensionProperty(name = "destructive", value = "true", parseValue = true)))
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_DELETE)
    public void ignore(@PathVariable("id") String id) {
        agentTermDiscoveryService.ignore(id, OrganizationContext.getOrganizationId());
    }
}
