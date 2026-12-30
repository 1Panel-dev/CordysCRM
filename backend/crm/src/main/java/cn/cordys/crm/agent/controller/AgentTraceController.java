package cn.cordys.crm.agent.controller;

import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.pager.Pager;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.agent.chat.AgentTraceService;
import cn.cordys.crm.agent.dto.AgentTraceEventResponse;
import cn.cordys.crm.agent.dto.AgentTraceQueryRequest;
import cn.cordys.crm.agent.dto.AgentTraceResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.apache.shiro.authz.annotation.RequiresPermissions;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/agent-trace")
@Tag(name = "Agent执行日志")
@RequiredArgsConstructor
public class AgentTraceController {

    private final AgentTraceService agentTraceService;

    @PostMapping("/page")
    @Operation(operationId = "agentPageTraces", summary = "分页查询执行日志")
    @RequiresPermissions(PermissionConstants.OPERATION_LOG_READ)
    public Pager<List<AgentTraceResponse>> page(
            @Validated @RequestBody AgentTraceQueryRequest request) {
        return agentTraceService.page(request, OrganizationContext.getOrganizationId());
    }

    @GetMapping("/detail/{id}")
    @Operation(operationId = "agentGetTraceDetail", summary = "查询执行日志详情")
    @RequiresPermissions(PermissionConstants.OPERATION_LOG_READ)
    public AgentTraceEventResponse eventDetail(@PathVariable("id") String id) {
        return agentTraceService.getEventDetail(id, OrganizationContext.getOrganizationId());
    }
}
