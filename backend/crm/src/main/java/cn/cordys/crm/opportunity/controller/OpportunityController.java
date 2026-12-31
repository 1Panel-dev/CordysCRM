package cn.cordys.crm.opportunity.controller;

import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.common.constants.BusinessModuleField;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.FormKeyConstants;
import cn.cordys.common.constants.InternalUserView;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.dto.ChartAnalysisRequest;
import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.dto.ExportDTO;
import cn.cordys.common.dto.ResourceTabEnableDTO;
import cn.cordys.common.dto.chart.ChartResult;
import cn.cordys.common.dto.stage.StageSortRequest;
import cn.cordys.common.pager.PagerWithOption;
import cn.cordys.common.permission.CsBatchPermission;
import cn.cordys.common.permission.CsPermission;
import cn.cordys.common.permission.ParentResourcePermissionService;
import cn.cordys.common.permission.RelatedResourcePermissionService;
import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.common.service.DataScopeService;
import cn.cordys.common.utils.ConditionFilterUtils;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.customer.dto.response.CustomerContactListAllResponse;
import cn.cordys.crm.opportunity.domain.Opportunity;
import cn.cordys.crm.opportunity.dto.request.OpportunityAddRequest;
import cn.cordys.crm.opportunity.dto.request.OpportunityBatchTransferRequest;
import cn.cordys.crm.opportunity.dto.request.OpportunityExportRequest;
import cn.cordys.crm.opportunity.dto.request.OpportunityExportSelectRequest;
import cn.cordys.crm.opportunity.dto.request.OpportunityPageRequest;
import cn.cordys.crm.opportunity.dto.request.OpportunitySearchStatisticRequest;
import cn.cordys.crm.opportunity.dto.request.OpportunityStageRequest;
import cn.cordys.crm.opportunity.dto.request.OpportunityTransferRequest;
import cn.cordys.crm.opportunity.dto.request.OpportunityUpdateRequest;
import cn.cordys.crm.opportunity.dto.response.OpportunityDetailResponse;
import cn.cordys.crm.opportunity.dto.response.OpportunityListResponse;
import cn.cordys.crm.opportunity.dto.response.OpportunitySearchStatisticResponse;
import cn.cordys.crm.opportunity.service.OpportunityExportService;
import cn.cordys.crm.opportunity.service.OpportunityService;
import cn.cordys.crm.system.constants.ExportConstants;
import cn.cordys.crm.system.dto.request.ImportRequest;
import cn.cordys.crm.system.dto.request.ResourceBatchEditRequest;
import cn.cordys.crm.system.dto.response.BatchAffectReasonResponse;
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

@Tag(name = "商机")
@RestController
@RequestMapping("/opportunity")
public class OpportunityController {
    @Resource
    private ParentResourcePermissionService parentPermissions;

    @Resource
    private OpportunityService opportunityService;
    @Resource
    private ModuleFormCacheService moduleFormCacheService;
    @Resource
    private DataScopeService dataScopeService;
    @Resource
    private OpportunityExportService opportunityExportService;
    @Resource
    private RelatedResourcePermissionService relatedResourcePermissionService;
    @Resource
    private ResourcePermissionService resourcePermissionService;

    @GetMapping("/module/form")
    @Operation(summary = "获取表单配置")
    public ModuleFormConfigDTO getModuleFormConfig() {
        return moduleFormCacheService.getBusinessFormConfig(FormKey.OPPORTUNITY.getKey(),
                OrganizationContext.getOrganizationId());
    }

    @PostMapping("/page")
    @CsPermission(PermissionConstants.OPPORTUNITY_MANAGEMENT_READ)
    @Operation(summary = "商机列表")
    public PagerWithOption<List<OpportunityListResponse>> list(@Validated @RequestBody OpportunityPageRequest request) {
        ConditionFilterUtils.parseCondition(request, FormKey.OPPORTUNITY.getKey());
        DeptDataPermissionDTO deptDataPermission = dataScopeService.getDeptDataPermission(SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), request.getViewId(),
                PermissionConstants.OPPORTUNITY_MANAGEMENT_READ);
        return opportunityService.list(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId(),
                deptDataPermission, false);
    }

    @PostMapping("/statistic")
    @CsPermission(PermissionConstants.OPPORTUNITY_MANAGEMENT_READ)
    @Operation(summary = "商机统计")
    public OpportunitySearchStatisticResponse searchStatistic(
            @Validated @RequestBody OpportunitySearchStatisticRequest request) {
        ConditionFilterUtils.parseCondition(request, FormKey.OPPORTUNITY.getKey());
        DeptDataPermissionDTO deptDataPermission = dataScopeService.getDeptDataPermission(SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), request.getViewId(),
                PermissionConstants.OPPORTUNITY_MANAGEMENT_READ);
        return opportunityService.searchStatistic(request, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), deptDataPermission);
    }

    @PostMapping("/add")
    @CsPermission(PermissionConstants.OPPORTUNITY_MANAGEMENT_ADD)
    @Operation(summary = "添加商机")
    public Opportunity add(@Validated @RequestBody OpportunityAddRequest request) {
        parentPermissions.checkParent(BusinessModuleField.OPPORTUNITY_CUSTOMER_NAME, null, request.getCustomerId());
        return opportunityService.add(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/update")
    @CsPermission(value = PermissionConstants.OPPORTUNITY_MANAGEMENT_UPDATE, resourceId = "{#request.id}", formType = FormKeyConstants.OPPORTUNITY)
    @Operation(summary = "更新商机")
    public Opportunity update(@Validated @RequestBody OpportunityUpdateRequest request) {
        parentPermissions.checkParent(BusinessModuleField.OPPORTUNITY_CUSTOMER_NAME, request.getId(),
                request.getCustomerId());
        return opportunityService.update(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @GetMapping("/delete/{id}")
    @Operation(summary = "删除商机")
    @CsPermission(value = PermissionConstants.OPPORTUNITY_MANAGEMENT_DELETE, resourceId = "{#id}", formType = FormKeyConstants.OPPORTUNITY)
    public void deleteOpportunity(@PathVariable String id) {
        opportunityService.deleteWithApprovalCheck(id, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    @PostMapping("/batch/transfer")
    @CsBatchPermission(value = PermissionConstants.OPPORTUNITY_MANAGEMENT_TRANSFER, resourceId = "{#request.ids}", formType = FormKeyConstants.OPPORTUNITY)
    @Operation(summary = "批量转移商机")
    public BatchAffectReasonResponse batchTransfer(@Validated @RequestBody OpportunityBatchTransferRequest request) {
        return opportunityService.batchTransfer(request, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    /**
     * 单独转移商机
     * <p>
     * 与批量转移同一套权限码和转移逻辑, 但走单资源入口: 除了角色权限位和数据权限, 还会校验该商机当前
     * 审批状态是否允许转移, 并接收提交人填写的变更说明。
     */
    @PostMapping("/transfer")
    @CsPermission(value = PermissionConstants.OPPORTUNITY_MANAGEMENT_TRANSFER, resourceId = "{#request.id}", formType = FormKeyConstants.OPPORTUNITY)
    @Operation(summary = "转移商机")
    public BatchAffectReasonResponse transfer(@Validated @RequestBody OpportunityTransferRequest request) {
        return opportunityService.transfer(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/batch/delete")
    @CsBatchPermission(value = PermissionConstants.OPPORTUNITY_MANAGEMENT_DELETE, resourceId = "{#ids}", formType = FormKeyConstants.OPPORTUNITY)
    @Operation(summary = "批量删除商机")
    public void delete(@RequestBody @NotEmpty List<String> ids) {
        opportunityService.batchDelete(ids, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @GetMapping("/get/{id}")
    @CsPermission(value = PermissionConstants.OPPORTUNITY_MANAGEMENT_READ, resourceId = "{#id}", formType = FormKeyConstants.OPPORTUNITY)
    @Operation(summary = "商机详情")
    public OpportunityDetailResponse get(@PathVariable String id) {
        return opportunityService.getWithDataPermissionCheck(id, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    @PostMapping("/update/stage")
    @CsPermission(value = PermissionConstants.OPPORTUNITY_MANAGEMENT_UPDATE, resourceId = "{#request.id}", formType = FormKeyConstants.OPPORTUNITY)
    @RequiresPermissions(value = { PermissionConstants.OPPORTUNITY_MANAGEMENT_UPDATE,
            PermissionConstants.OPPORTUNITY_MANAGEMENT_RESIGN }, logical = Logical.OR)
    @Operation(summary = "更新商机阶段")
    public void updateStage(@Validated @RequestBody OpportunityStageRequest request) {
        opportunityService.updateStage(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/batch/update")
    @CsBatchPermission(value = PermissionConstants.OPPORTUNITY_MANAGEMENT_UPDATE, resourceId = "{#request.ids}", formType = FormKeyConstants.OPPORTUNITY)
    @Operation(summary = "批量更新商机")
    public BatchAffectReasonResponse batchUpdate(@Validated @RequestBody ResourceBatchEditRequest request) {
        return opportunityService.batchUpdate(request, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    @GetMapping("/tab")
    @CsPermission(PermissionConstants.OPPORTUNITY_MANAGEMENT_READ)
    @Operation(summary = "所有商机和部门商机tab是否显示")
    public ResourceTabEnableDTO getTabEnableConfig() {
        return opportunityService.getTabEnableConfig(SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @GetMapping("/contact/list/{opportunityId}")
    @Operation(summary = "商机下的联系人列表")
    @CsPermission(value = PermissionConstants.OPPORTUNITY_MANAGEMENT_READ, resourceId = "{#opportunityId}", formType = FormKeyConstants.OPPORTUNITY)
    public CustomerContactListAllResponse list(@Validated @PathVariable String opportunityId) {
        return opportunityService.getContactList(opportunityId, OrganizationContext.getOrganizationId());
    }

    @PostMapping("/export-all")
    @Operation(summary = "商机导出全部")
    @RequiresPermissions({ PermissionConstants.OPPORTUNITY_MANAGEMENT_READ, PermissionConstants.OPPORTUNITY_MANAGEMENT_EXPORT })
    public String opportunityExportAll(@Validated @RequestBody OpportunityExportRequest request) {
        ConditionFilterUtils.parseCondition(request, FormKey.OPPORTUNITY.getKey());
        DeptDataPermissionDTO deptDataPermission = dataScopeService.getDeptDataPermission(SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), request.getViewId(),
                PermissionConstants.OPPORTUNITY_MANAGEMENT_READ);
        ExportDTO exportDTO = ExportDTO.builder()
                .exportType(ExportConstants.ExportType.OPPORTUNITY.name())
                .fileName(request.getFileName())
                .headList(request.getHeadList())
                .logModule(LogModule.OPPORTUNITY_INDEX)
                .locale(LocaleContextHolder.getLocale())
                .orgId(OrganizationContext.getOrganizationId())
                .userId(SessionUtils.getUserId())
                .deptDataPermission(deptDataPermission)
                .pageRequest(request)
                .formKey(FormKey.OPPORTUNITY.getKey())
                .build();
        return opportunityExportService.exportAllWithMergeStrategy(exportDTO);
    }

    @PostMapping("/export-select")
    @Operation(summary = "导出选中商机")
    @RequiresPermissions({ PermissionConstants.OPPORTUNITY_MANAGEMENT_READ, PermissionConstants.OPPORTUNITY_MANAGEMENT_EXPORT })
    public String opportunityExportSelect(@Validated @RequestBody OpportunityExportSelectRequest request) {
        String userId = SessionUtils.getUserId();
        String orgId = OrganizationContext.getOrganizationId();
        String customerId = request.getCustomerId();
        String permission = PermissionConstants.OPPORTUNITY_MANAGEMENT_READ;
        DeptDataPermissionDTO deptDataPermission;
        if (customerId != null) {
            resourcePermissionService.checkResourcePermission(PermissionConstants.CUSTOMER_MANAGEMENT_READ, customerId,
                    FormKeyConstants.CUSTOMER, userId, orgId);
            var roleScope = dataScopeService.getDeptDataPermission(userId, orgId, InternalUserView.ALL.name(), permission);
            var collaborationScope = relatedResourcePermissionService.getCustomerTabDataPermission(customerId,
                    userId, orgId);
            deptDataPermission = relatedResourcePermissionService.mergeCustomerTabDataPermission(roleScope,
                    collaborationScope, orgId);
        } else {
            deptDataPermission = InternalUserView.isVisible(request.getViewId(), permission)
                    ? dataScopeService.getDeptDataPermission(userId, orgId, request.getViewId(), permission)
                    : dataScopeService.getDeptDataPermission(userId, orgId, permission);
        }
        ExportDTO exportDTO = ExportDTO.builder()
                .exportType(ExportConstants.ExportType.OPPORTUNITY.name())
                .fileName(request.getFileName())
                .headList(request.getHeadList())
                .logModule(LogModule.OPPORTUNITY_INDEX)
                .locale(LocaleContextHolder.getLocale())
                .orgId(orgId)
                .userId(userId)
                .deptDataPermission(deptDataPermission)
                .selectIds(request.getIds())
                .selectRequest(request)
                .formKey(FormKey.OPPORTUNITY.getKey())
                .build();
        return opportunityExportService.exportSelectWithMergeStrategy(exportDTO);
    }

    @GetMapping("/template/download")
    @CsPermission(PermissionConstants.OPPORTUNITY_MANAGEMENT_IMPORT)
    @Operation(summary = "下载导入模板")
    public void downloadImportTpl(HttpServletResponse response) {
        opportunityService.downloadImportTpl(response, OrganizationContext.getOrganizationId());
    }

    @PostMapping("/import/pre-check")
    @Operation(summary = "导入检查")
    @CsPermission(PermissionConstants.OPPORTUNITY_MANAGEMENT_IMPORT)
    public ImportResponse preCheck(@Validated @RequestPart("request") ImportRequest request,
            @RequestPart(value = "file") MultipartFile file) {
        return opportunityService.importPreCheck(file, request.getImportType(),
                OrganizationContext.getOrganizationId());
    }

    @PostMapping("/import")
    @Operation(summary = "导入")
    @CsPermission(PermissionConstants.OPPORTUNITY_MANAGEMENT_IMPORT)
    public ImportResponse realImport(@Validated @RequestPart("request") ImportRequest request,
            @RequestPart(value = "file") MultipartFile file) {
        return opportunityService.realImport(file, request, OrganizationContext.getOrganizationId(),
                SessionUtils.getUserId());
    }

    @PostMapping("/sort")
    @Operation(summary = "商机阶段看板拖拽排序")
    @CsPermission(value = PermissionConstants.OPPORTUNITY_MANAGEMENT_UPDATE, resourceId = "{#request.dragNodeId}", formType = FormKeyConstants.OPPORTUNITY)
    public void sortModule(@Validated @RequestBody StageSortRequest request) {
        opportunityService.sort(request, SessionUtils.getUserId());
    }

    @PostMapping("/chart")
    @CsPermission(PermissionConstants.OPPORTUNITY_MANAGEMENT_READ)
    @Operation(summary = "客户图表生成")
    public List<ChartResult> chart(@Validated @RequestBody ChartAnalysisRequest request) {
        DeptDataPermissionDTO deptDataPermission = dataScopeService.getDeptDataPermission(SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), request.getViewId(),
                PermissionConstants.OPPORTUNITY_MANAGEMENT_READ);
        return opportunityService.chart(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId(),
                deptDataPermission);
    }
}
