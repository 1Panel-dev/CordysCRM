package cn.cordys.crm.agent.controller;

import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.groups.Updated;
import cn.cordys.common.pager.Pager;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.agent.domain.AgentTerm;
import cn.cordys.crm.agent.dto.AgentStatusRequest;
import cn.cordys.crm.agent.dto.AgentTermImportRequest;
import cn.cordys.crm.agent.dto.AgentTermQueryRequest;
import cn.cordys.crm.agent.dto.AgentTermRequest;
import cn.cordys.crm.agent.dto.AgentTermResponse;
import cn.cordys.crm.agent.service.AgentTermService;
import cn.cordys.crm.system.dto.response.ImportResponse;
import cn.cordys.security.SessionUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.extensions.Extension;
import io.swagger.v3.oas.annotations.extensions.ExtensionProperty;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.NotNull;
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
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@Tag(name = "Agent术语")
@RestController
@RequestMapping("/agent-term")
@RequiredArgsConstructor
public class AgentTermController {

    private final AgentTermService agentTermService;

    @PostMapping("/page")
    @Operation(operationId = "agentPageTerms", summary = "分页查询术语")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_READ)
    public Pager<List<AgentTermResponse>> page(@Validated @RequestBody AgentTermQueryRequest request) {
        return agentTermService.page(request, OrganizationContext.getOrganizationId());
    }

    @GetMapping("/get/{id}")
    @Operation(operationId = "agentGetTerm", summary = "获取术语详情")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_READ)
    public AgentTerm get(@PathVariable("id") String id) {
        return agentTermService.get(id, OrganizationContext.getOrganizationId());
    }

    @PostMapping("/add")
    @Operation(operationId = "agentAddTerm", summary = "新建术语")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_ADD)
    public void add(@Validated @RequestBody AgentTermRequest request) {
        agentTermService.add(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/update")
    @Operation(operationId = "agentUpdateTerm", summary = "编辑术语")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_UPDATE)
    public void update(@Validated({Default.class, Updated.class}) @RequestBody AgentTermRequest request) {
        agentTermService.update(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @DeleteMapping("/delete/{id}")
    @Operation(operationId = "agentDeleteTerm", summary = "删除术语")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_DELETE)
    public void delete(@PathVariable("id") String id) {
        agentTermService.delete(id, OrganizationContext.getOrganizationId());
    }

    @GetMapping("/template/download")
    @Operation(operationId = "agentDownloadTermImportTemplate", summary = "下载导入模板")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_ADD)
    public void downloadImportTemplate(HttpServletResponse response) {
        agentTermService.downloadImportTemplate(response);
    }

    @PostMapping("/import/pre-check")
    @Operation(operationId = "agentValidateTermImport", summary = "导入预检查")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_ADD)
    public ImportResponse validateImport(@Validated @RequestPart("request") AgentTermImportRequest request,
            @RequestPart("file") @NotNull MultipartFile file) {
        return agentTermService.importPreCheck(file, request.getCatalogId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/import")
    @Operation(operationId = "agentImportTerms", summary = "批量导入术语")
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_ADD)
    public ImportResponse importTerms(@Validated @RequestPart("request") AgentTermImportRequest request,
            @RequestPart("file") @NotNull MultipartFile file) {
        return agentTermService.importTerms(file, request.getCatalogId(),
                SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PutMapping("/status/{id}")
    @Operation(operationId = "agentSetTermEnabled", summary = "设置术语启用状态", extensions = @Extension(name = "x-mcp",
            properties = @ExtensionProperty(name = "name", value = "agent-term_switch")))
    @RequiresPermissions(PermissionConstants.SYSTEM_SETTING_UPDATE)
    public void setEnabled(@PathVariable("id") String id, @Validated @RequestBody AgentStatusRequest request) {
        agentTermService.setEnabled(id, request.enable(), SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }
}
