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
import cn.cordys.common.utils.ConditionFilterUtils;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.contract.domain.ContractPaymentRecord;
import cn.cordys.crm.contract.dto.request.ContractPaymentRecordAddRequest;
import cn.cordys.crm.contract.dto.request.ContractPaymentRecordExportRequest;
import cn.cordys.crm.contract.dto.request.ContractPaymentRecordExportSelectRequest;
import cn.cordys.crm.contract.dto.request.ContractPaymentRecordPageRequest;
import cn.cordys.crm.contract.dto.request.ContractPaymentRecordStatisticRequest;
import cn.cordys.crm.contract.dto.request.ContractPaymentRecordUpdateRequest;
import cn.cordys.crm.contract.dto.response.ContractPaymentRecordGetResponse;
import cn.cordys.crm.contract.dto.response.ContractPaymentRecordResponse;
import cn.cordys.crm.contract.dto.response.ContractPaymentRecordStatisticResponse;
import cn.cordys.crm.contract.service.ContractPaymentRecordExportService;
import cn.cordys.crm.contract.service.ContractPaymentRecordService;
import cn.cordys.crm.system.constants.ExportConstants;
import cn.cordys.crm.system.dto.request.ImportRequest;
import cn.cordys.crm.system.dto.request.ResourceBatchEditRequest;
import cn.cordys.crm.system.dto.response.ImportResponse;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.security.SessionUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.NotEmpty;
import org.apache.shiro.authz.annotation.Logical;
import org.apache.shiro.authz.annotation.RequiresPermissions;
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

/**
 * @author song-cc-rock
 */
@Tag(name = "合同回款记录")
@RestController
@RequestMapping("/contract/payment-record")
public class ContractPaymentRecordController {
    @Resource
    private ParentResourcePermissionService parentPermissions;

    @Resource
    private ModuleFormCacheService moduleFormCacheService;
    @Resource
    private DataScopeService dataScopeService;
    @Resource
    private ResourcePermissionService resourcePermissionService;
    @Resource
    private RelatedResourcePermissionService relatedResourcePermissionService;
    @Resource
    private ContractPaymentRecordService contractPaymentRecordService;
    @Resource
    private ContractPaymentRecordExportService contractPaymentRecordExportService;

    @GetMapping("/module/form")
    @Operation(summary = "获取表单配置")
    public ModuleFormConfigDTO getModuleFormConfig() {
        return moduleFormCacheService.getBusinessFormConfig(FormKey.CONTRACT_PAYMENT_RECORD.getKey(),
                OrganizationContext.getOrganizationId());
    }

    @PostMapping("/page")
    @CsPermission(PermissionConstants.CONTRACT_PAYMENT_RECORD_READ)
    @Operation(summary = "回款记录列表")
    public PagerWithOption<List<ContractPaymentRecordResponse>> list(
            @Validated @RequestBody ContractPaymentRecordPageRequest request) {
        ConditionFilterUtils.parseCondition(request, FormKey.CONTRACT_PAYMENT_RECORD.getKey());
        DeptDataPermissionDTO deptDataPermission = dataScopeService.getDeptDataPermission(SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), request.getViewId(),
                PermissionConstants.CONTRACT_PAYMENT_RECORD_READ);
        return contractPaymentRecordService.list(request, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), deptDataPermission);
    }

    @PostMapping("/add")
    @RequiresPermissions(value = { PermissionConstants.CONTRACT_PAYMENT_RECORD_ADD,
            PermissionConstants.CONTRACT_PAYMENT }, logical = Logical.OR)
    @Operation(summary = "添加回款记录")
    public ContractPaymentRecord add(@Validated @RequestBody ContractPaymentRecordAddRequest request) {
        parentPermissions.checkContractField(FormKey.CONTRACT_PAYMENT_RECORD, null, request.getModuleFields());
        return contractPaymentRecordService.add(request, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    @PostMapping("/update")
    @CsPermission(value = PermissionConstants.CONTRACT_PAYMENT_RECORD_UPDATE, resourceId = "{#request.id}", formType = FormKeyConstants.CONTRACT_PAYMENT_RECORD)
    @Operation(summary = "修改回款记录")
    public ContractPaymentRecord update(@Validated @RequestBody ContractPaymentRecordUpdateRequest request) {
        parentPermissions.checkContractField(FormKey.CONTRACT_PAYMENT_RECORD, request.getId(),
                request.getModuleFields());
        return contractPaymentRecordService.update(request, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    @PostMapping("/batch/update")
    @CsBatchPermission(value = PermissionConstants.CONTRACT_PAYMENT_RECORD_UPDATE, resourceId = "{#request.ids}", formType = FormKeyConstants.CONTRACT_PAYMENT_RECORD)
    @Operation(summary = "批量更新合同回款记录")
    public void batchUpdate(@Validated @RequestBody ResourceBatchEditRequest request) {
        contractPaymentRecordService.batchUpdate(request, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    @GetMapping("/delete/{id}")
    @CsPermission(value = PermissionConstants.CONTRACT_PAYMENT_RECORD_DELETE, resourceId = "{#id}", formType = FormKeyConstants.CONTRACT_PAYMENT_RECORD)
    @Operation(summary = "删除回款记录")
    public void delete(@PathVariable String id) {
        contractPaymentRecordService.delete(id);
    }

    @PostMapping("/batch/delete")
    @CsBatchPermission(value = PermissionConstants.CONTRACT_PAYMENT_RECORD_DELETE, resourceId = "{#ids}", formType = FormKeyConstants.CONTRACT_PAYMENT_RECORD)
    @Operation(summary = "批量删除回款记录")
    public void batchDelete(@RequestBody @NotEmpty List<String> ids) {
        contractPaymentRecordService.batchDelete(ids, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    @GetMapping("/get/{id}")
    @CsPermission(value = PermissionConstants.CONTRACT_PAYMENT_RECORD_READ, resourceId = "{#id}", formType = FormKeyConstants.CONTRACT_PAYMENT_RECORD)
    @Operation(summary = "回款记录详情")
    public ContractPaymentRecordGetResponse get(@PathVariable String id) {
        return contractPaymentRecordService.get(id);
    }

    @GetMapping("/tab")
    @CsPermission(PermissionConstants.CONTRACT_PAYMENT_RECORD_READ)
    @Operation(summary = "视图TAB显示配置")
    public ResourceTabEnableDTO getTabEnableConfig() {
        return contractPaymentRecordService.getTabEnableConfig(SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    @GetMapping("/template/download")
    @CsPermission(PermissionConstants.CONTRACT_PAYMENT_RECORD_IMPORT)
    @Operation(summary = "下载导入模板")
    public void downloadImportTpl(HttpServletResponse response) {
        contractPaymentRecordService.downloadImportTpl(response, OrganizationContext.getOrganizationId());
    }

    @PostMapping("/import/pre-check")
    @Operation(summary = "导入检查")
    @CsPermission(PermissionConstants.CONTRACT_PAYMENT_RECORD_IMPORT)
    public ImportResponse preCheck(@Validated @RequestPart("request") ImportRequest request,
            @RequestPart(value = "file") MultipartFile file) {
        return contractPaymentRecordService.importPreCheck(file, request.getImportType(),
                OrganizationContext.getOrganizationId());
    }

    @PostMapping("/import")
    @Operation(summary = "导入")
    @CsPermission(PermissionConstants.CONTRACT_PAYMENT_RECORD_IMPORT)
    public ImportResponse realImport(@Validated @RequestPart("request") ImportRequest request,
            @RequestPart(value = "file") MultipartFile file) {
        return contractPaymentRecordService.realImport(file, request, OrganizationContext.getOrganizationId(),
                SessionUtils.getUserId());
    }

    @PostMapping("/export-select")
    @Operation(summary = "导出选中回款记录")
    @CsPermission(PermissionConstants.CONTRACT_PAYMENT_RECORD_EXPORT)
    public String exportSelect(@Validated @RequestBody ContractPaymentRecordExportSelectRequest request) {
        String userId = SessionUtils.getUserId();
        String orgId = OrganizationContext.getOrganizationId();
        String customerId = request.getCustomerId();
        String permission = PermissionConstants.CONTRACT_PAYMENT_RECORD_READ;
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
            resourcePermissionService.checkBatchResourcePermission(PermissionConstants.CONTRACT_PAYMENT_RECORD_EXPORT,
                    request.getIds(), FormKeyConstants.CONTRACT_PAYMENT_RECORD, userId, orgId);
            deptDataPermission = dataScopeService.getDeptDataPermission(userId, orgId, permission);
        }
        ExportDTO exportDTO = ExportDTO.builder().exportType(ExportConstants.ExportType.CONTRACT_PAYMENT_RECORD.name())
                .fileName(request.getFileName()).headList(request.getHeadList())
                .logModule(LogModule.CONTRACT_PAYMENT_RECORD).locale(LocaleContextHolder.getLocale())
                .orgId(orgId).userId(userId)
                .deptDataPermission(deptDataPermission).selectIds(request.getIds())
                .selectRequest(request).formKey(FormKey.CONTRACT_PAYMENT_RECORD.getKey())
                .build();
        return contractPaymentRecordExportService.exportSelectWithMergeStrategy(exportDTO);
    }

    @PostMapping("/export-all")
    @Operation(summary = "导出全部回款记录")
    @CsPermission(PermissionConstants.CONTRACT_PAYMENT_RECORD_EXPORT)
    public String exportAll(@Validated @RequestBody ContractPaymentRecordExportRequest request) {
        ConditionFilterUtils.parseCondition(request, FormKey.CONTRACT_PAYMENT_RECORD.getKey());
        DeptDataPermissionDTO deptDataPermission = dataScopeService.getDeptDataPermission(SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), request.getViewId(),
                PermissionConstants.CONTRACT_PAYMENT_RECORD_READ);
        ExportDTO exportDTO = ExportDTO.builder().exportType(ExportConstants.ExportType.CONTRACT_PAYMENT_RECORD.name())
                .fileName(request.getFileName()).headList(request.getHeadList())
                .logModule(LogModule.CONTRACT_PAYMENT_RECORD).locale(LocaleContextHolder.getLocale())
                .orgId(OrganizationContext.getOrganizationId()).userId(SessionUtils.getUserId())
                .deptDataPermission(deptDataPermission).pageRequest(request)
                .formKey(FormKey.CONTRACT_PAYMENT_RECORD.getKey())
                .build();
        return contractPaymentRecordExportService.exportAllWithMergeStrategy(exportDTO);
    }

    @PostMapping("/statistic")
    @CsPermission(PermissionConstants.CONTRACT_PAYMENT_RECORD_READ)
    @Operation(summary = "回款统计")
    public ContractPaymentRecordStatisticResponse searchStatistic(
            @Validated @RequestBody ContractPaymentRecordStatisticRequest request) {
        ConditionFilterUtils.parseCondition(request, FormKey.CONTRACT_PAYMENT_RECORD.getKey());
        DeptDataPermissionDTO deptDataPermission = dataScopeService.getDeptDataPermission(SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), request.getViewId(),
                PermissionConstants.CONTRACT_PAYMENT_RECORD_READ);
        return contractPaymentRecordService.searchStatistic(request, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), deptDataPermission);
    }
}
