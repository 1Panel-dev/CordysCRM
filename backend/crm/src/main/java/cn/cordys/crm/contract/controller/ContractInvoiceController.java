package cn.cordys.crm.contract.controller;

import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.FormKeyConstants;
import cn.cordys.common.constants.InternalUserView;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.dto.ExportDTO;
import cn.cordys.common.dto.ResourceTabEnableDTO;
import cn.cordys.common.pager.PagerWithOption;
import cn.cordys.common.permission.CsBatchPermission;
import cn.cordys.common.permission.CsPermission;
import cn.cordys.common.permission.ParentResourcePermissionService;
import cn.cordys.common.permission.RelatedResourcePermissionService;
import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.common.service.DataScopeService;
import cn.cordys.common.statistic.ListStatisticRequest;
import cn.cordys.common.statistic.ListStatisticResponse;
import cn.cordys.common.utils.ConditionFilterUtils;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.contract.domain.ContractInvoice;
import cn.cordys.crm.contract.dto.request.ContractInvoiceAddRequest;
import cn.cordys.crm.contract.dto.request.ContractInvoiceExportRequest;
import cn.cordys.crm.contract.dto.request.ContractInvoiceExportSelectRequest;
import cn.cordys.crm.contract.dto.request.ContractInvoicePageRequest;
import cn.cordys.crm.contract.dto.request.ContractInvoiceUpdateRequest;
import cn.cordys.crm.contract.dto.response.ContractInvoiceGetResponse;
import cn.cordys.crm.contract.dto.response.ContractInvoiceListResponse;
import cn.cordys.crm.contract.service.ContractInvoiceExportService;
import cn.cordys.crm.contract.service.ContractInvoiceService;
import cn.cordys.crm.system.constants.ExportConstants;
import cn.cordys.crm.system.dto.request.ImportRequest;
import cn.cordys.crm.system.dto.response.ImportResponse;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.security.SessionUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.NotEmpty;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@Tag(name = "发票")
@RestController
@RequestMapping("/invoice")
public class ContractInvoiceController {
    @Resource
    private ParentResourcePermissionService parentPermissions;
    @Resource
    private ContractInvoiceService contractInvoiceService;
    @Resource
    private ContractInvoiceExportService contractInvoiceExportService;
    @Resource
    private DataScopeService dataScopeService;
    @Resource
    private ResourcePermissionService resourcePermissionService;
    @Resource
    private RelatedResourcePermissionService relatedResourcePermissionService;

    @GetMapping("/module/form")
    @Operation(summary = "获取表单配置")
    public ModuleFormConfigDTO getModuleFormConfig() {
        return contractInvoiceService.getBusinessFormConfig(OrganizationContext.getOrganizationId());
    }

    @PostMapping("/page")
    @CsPermission(PermissionConstants.CONTRACT_INVOICE_READ)
    @Operation(summary = "列表")
    public PagerWithOption<List<ContractInvoiceListResponse>> list(
            @Validated @RequestBody ContractInvoicePageRequest request) {
        ConditionFilterUtils.parseCondition(request, FormKey.INVOICE.getKey());
        DeptDataPermissionDTO deptDataPermission = dataScopeService.getDeptDataPermission(SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), request.getViewId(),
                PermissionConstants.CONTRACT_INVOICE_READ);
        return contractInvoiceService.list(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId(),
                deptDataPermission);
    }

    @PostMapping("/statistic")
    @CsPermission(PermissionConstants.CONTRACT_INVOICE_READ)
    @Operation(summary = "发票列表统计")
    public ListStatisticResponse searchStatistic(@Validated @RequestBody ListStatisticRequest request) {
        ConditionFilterUtils.parseCondition(request, FormKey.INVOICE.getKey());
        DeptDataPermissionDTO deptDataPermission = dataScopeService.getDeptDataPermission(SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), request.getViewId(),
                PermissionConstants.CONTRACT_INVOICE_READ);
        return contractInvoiceService.searchStatistic(request, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), deptDataPermission);
    }

    @GetMapping("/get/snapshot/{id}")
    @CsPermission(value = PermissionConstants.CONTRACT_INVOICE_READ, resourceId = "{#id}", formType = FormKeyConstants.INVOICE)
    @Operation(summary = "获取详情快照")
    public ContractInvoiceGetResponse getSnapshot(@PathVariable("id") String id) {
        return contractInvoiceService.getSnapshot(id, OrganizationContext.getOrganizationId());
    }

    @GetMapping("/get/{id}")
    @CsPermission(value = PermissionConstants.CONTRACT_INVOICE_READ, resourceId = "{#id}", formType = FormKeyConstants.INVOICE)
    @Operation(summary = "详情")
    public ContractInvoiceGetResponse get(@PathVariable("id") String id) {
        return contractInvoiceService.get(id, OrganizationContext.getOrganizationId());
    }

    @PostMapping("/add")
    @CsPermission(PermissionConstants.CONTRACT_INVOICE_ADD)
    @Operation(summary = "创建")
    public ContractInvoice add(@Validated @RequestBody ContractInvoiceAddRequest request) {
        parentPermissions.checkContractField(FormKey.INVOICE, null, request.getModuleFields());
        return contractInvoiceService.add(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/update")
    @CsPermission(value = PermissionConstants.CONTRACT_INVOICE_UPDATE, resourceId = "{#request.id}", formType = FormKeyConstants.INVOICE)
    @Operation(summary = "更新")
    public ContractInvoice update(@Validated @RequestBody ContractInvoiceUpdateRequest request) {
        parentPermissions.checkContractField(FormKey.INVOICE, request.getId(), request.getModuleFields());
        return contractInvoiceService.update(request, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    @GetMapping("/delete/{id}")
    @CsPermission(value = PermissionConstants.CONTRACT_INVOICE_DELETE, resourceId = "{#id}", formType = FormKeyConstants.INVOICE)
    @Operation(summary = "删除")
    public void delete(@PathVariable("id") String id) {
        contractInvoiceService.deleteWithApprovalCheck(id, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    @GetMapping("/module/form/snapshot/{id}")
    @CsPermission(value = PermissionConstants.CONTRACT_INVOICE_READ, resourceId = "{#id}", formType = FormKeyConstants.INVOICE)
    @Operation(summary = "获取表单快照配置")
    public ModuleFormConfigDTO getFormSnapshot(@PathVariable("id") String id) {
        return contractInvoiceService.getFormSnapshot(id, OrganizationContext.getOrganizationId());
    }

    @GetMapping("/tab")
    @CsPermission(PermissionConstants.CONTRACT_INVOICE_READ)
    @Operation(summary = "tab是否显示")
    public ResourceTabEnableDTO getTabEnableConfig() {
        return contractInvoiceService.getTabEnableConfig(SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    @PostMapping("/export-select")
    @Operation(summary = "导出选中发票")
    @CsPermission(PermissionConstants.CONTRACT_INVOICE_EXPORT)
    public String exportSelect(@Validated @RequestBody ContractInvoiceExportSelectRequest request) {
        String userId = SessionUtils.getUserId();
        String orgId = OrganizationContext.getOrganizationId();
        String customerId = request.getCustomerId();
        String permission = PermissionConstants.CONTRACT_INVOICE_READ;
        DeptDataPermissionDTO deptDataPermission;
        if (customerId != null) {
            resourcePermissionService.checkPermission(permission);
            resourcePermissionService.checkResourcePermission(PermissionConstants.CUSTOMER_MANAGEMENT_READ, customerId,
                    FormKeyConstants.CUSTOMER, userId, orgId);
            var roleScope = dataScopeService.getDeptDataPermission(userId, orgId, InternalUserView.ALL.name(),
                    permission);
            var collaborationScope = relatedResourcePermissionService.getCustomerTabDataPermission(customerId,
                    userId, orgId);
            deptDataPermission = relatedResourcePermissionService.mergeCustomerTabDataPermission(roleScope,
                    collaborationScope, orgId);
        } else {
            resourcePermissionService.checkBatchResourcePermission(PermissionConstants.CONTRACT_INVOICE_EXPORT,
                    request.getIds(), FormKeyConstants.INVOICE, userId, orgId);
            deptDataPermission = dataScopeService.getDeptDataPermission(userId, orgId, permission);
        }
        ExportDTO exportDTO = ExportDTO.builder()
                .exportType(ExportConstants.ExportType.CONTRACT_INVOICE.name())
                .fileName(request.getFileName())
                .headList(request.getHeadList())
                .logModule(LogModule.CONTRACT_INVOICE)
                .locale(LocaleContextHolder.getLocale())
                .orgId(orgId)
                .userId(userId)
                .deptDataPermission(deptDataPermission)
                .selectIds(request.getIds())
                .selectRequest(request)
                .formKey(FormKey.INVOICE.getKey())
                .build();
        return contractInvoiceExportService.exportSelectWithMergeStrategy(exportDTO);
    }

    @PostMapping("/export-all")
    @Operation(summary = "导出全部合同")
    @CsPermission(PermissionConstants.CONTRACT_INVOICE_EXPORT)
    public String exportAll(@Validated @RequestBody ContractInvoiceExportRequest request) {
        ConditionFilterUtils.parseCondition(request, FormKey.INVOICE.getKey());
        DeptDataPermissionDTO deptDataPermission = dataScopeService.getDeptDataPermission(SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), request.getViewId(),
                PermissionConstants.CONTRACT_INVOICE_READ);
        ExportDTO exportDTO = ExportDTO.builder()
                .exportType(ExportConstants.ExportType.CONTRACT_INVOICE.name())
                .fileName(request.getFileName())
                .headList(request.getHeadList())
                .logModule(LogModule.CONTRACT_INVOICE)
                .locale(LocaleContextHolder.getLocale())
                .orgId(OrganizationContext.getOrganizationId())
                .userId(SessionUtils.getUserId())
                .deptDataPermission(deptDataPermission)
                .pageRequest(request)
                .formKey(FormKey.INVOICE.getKey())
                .build();
        return contractInvoiceExportService.exportAllWithMergeStrategy(exportDTO);
    }

    @PostMapping("/batch/delete")
    @CsBatchPermission(value = PermissionConstants.CONTRACT_INVOICE_DELETE, resourceId = "{#ids}", formType = FormKeyConstants.INVOICE)
    @Operation(summary = "批量删除发票")
    public void batchDelete(@RequestBody @NotEmpty List<String> ids) {
        contractInvoiceService.batchDelete(ids, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @GetMapping("/template/download")
    @CsPermission(PermissionConstants.CONTRACT_INVOICE_IMPORT)
    @Operation(summary = "下载导入模板")
    public void downloadImportTpl(HttpServletResponse response) {
        contractInvoiceService.downloadImportTpl(response, OrganizationContext.getOrganizationId());
    }

    @PostMapping("/import/pre-check")
    @Operation(summary = "导入检查")
    @CsPermission(PermissionConstants.CONTRACT_INVOICE_IMPORT)
    public ImportResponse preCheck(@Validated @RequestPart("request") ImportRequest request,
            @RequestPart(value = "file") MultipartFile file) {
        return contractInvoiceService.importPreCheck(file, request.getImportType(),
                OrganizationContext.getOrganizationId());
    }

    @PostMapping("/import")
    @Operation(summary = "导入")
    @CsPermission(PermissionConstants.CONTRACT_INVOICE_IMPORT)
    public ImportResponse realImport(@Validated @RequestPart("request") ImportRequest request,
            @RequestPart(value = "file") MultipartFile file) {
        return contractInvoiceService.realImport(file, request, OrganizationContext.getOrganizationId(),
                SessionUtils.getUserId());
    }
}
