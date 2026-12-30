package cn.cordys.crm.agent.controller;

import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.groups.Updated;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.agent.dto.AgentTermCatalogRequest;
import cn.cordys.crm.agent.dto.AgentTermCatalogResponse;
import cn.cordys.crm.agent.service.AgentTermCatalogService;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "Agent术语分类")
@RestController
@RequestMapping("/agent-term-catalog")
@RequiredArgsConstructor
public class AgentTermCatalogController {

    private final AgentTermCatalogService agentTermCatalogService;

    @GetMapping("/list")
    @Operation(operationId = "agentListTermCatalogs", summary = "查询术语分类列表（侧边栏）")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_READ)
    public List<AgentTermCatalogResponse> list() {
        return agentTermCatalogService.list(OrganizationContext.getOrganizationId());
    }

    @PostMapping("/add")
    @Operation(operationId = "agentAddTermCatalog", summary = "新增术语分类")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_ADD)
    public void add(@Validated @RequestBody AgentTermCatalogRequest request) {
        agentTermCatalogService.add(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/update")
    @Operation(operationId = "agentUpdateTermCatalog", summary = "修改术语分类")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_UPDATE)
    public void update(@Validated({Default.class, Updated.class}) @RequestBody AgentTermCatalogRequest request) {
        agentTermCatalogService.update(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @DeleteMapping("/delete/{id}")
    @Operation(operationId = "agentDeleteTermCatalog", summary = "删除术语分类")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_DELETE)
    public void delete(@PathVariable("id") String id) {
        agentTermCatalogService.delete(id, OrganizationContext.getOrganizationId());
    }
}
