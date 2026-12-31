package cn.cordys.crm.opportunity.controller;

import cn.cordys.common.constants.BusinessModuleField;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.FormKeyConstants;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.dto.ResourceTabEnableDTO;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.pager.PagerWithOption;
import cn.cordys.common.permission.CsBatchPermission;
import cn.cordys.common.permission.CsPermission;
import cn.cordys.common.permission.ParentResourcePermissionService;
import cn.cordys.common.permission.PermissionUtils;
import cn.cordys.common.permission.RelatedResourcePermissionService;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.service.DataScopeService;
import cn.cordys.common.statistic.ListStatisticRequest;
import cn.cordys.common.statistic.ListStatisticResponse;
import cn.cordys.common.utils.ConditionFilterUtils;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.opportunity.domain.OpportunityQuotation;
import cn.cordys.crm.opportunity.dto.request.OpportunityQuotationAddRequest;
import cn.cordys.crm.opportunity.dto.request.OpportunityQuotationBatchRequest;
import cn.cordys.crm.opportunity.dto.request.OpportunityQuotationBatchVoidedRequest;
import cn.cordys.crm.opportunity.dto.request.OpportunityQuotationEditRequest;
import cn.cordys.crm.opportunity.dto.request.OpportunityQuotationPageRequest;
import cn.cordys.crm.opportunity.dto.response.OpportunityQuotationGetResponse;
import cn.cordys.crm.opportunity.dto.response.OpportunityQuotationListResponse;
import cn.cordys.crm.opportunity.service.OpportunityQuotationService;
import cn.cordys.crm.system.dto.request.ResourceBatchEditRequest;
import cn.cordys.crm.system.dto.response.BatchAffectReasonResponse;
import cn.cordys.crm.system.dto.response.BatchAffectSkipResponse;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.security.SessionUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "商机报价单")
@RestController
@RequestMapping("/opportunity/quotation")
public class OpportunityQuotationController {
    @Resource
    private ParentResourcePermissionService parentPermissions;

    @Resource
    private OpportunityQuotationService opportunityQuotationService;
    @Resource
    private ModuleFormCacheService moduleFormCacheService;
    @Resource
    private DataScopeService dataScopeService;
    @Resource
    private RelatedResourcePermissionService relatedResourcePermissionService;

    @GetMapping("/module/form")
    @Operation(summary = "获取表单配置")
    public ModuleFormConfigDTO getModuleFormConfig() {
        return moduleFormCacheService.getBusinessFormConfig(FormKey.QUOTATION.getKey(),
                OrganizationContext.getOrganizationId());
    }

    @PostMapping("/page")
    @Operation(summary = "报价单列表")
    public PagerWithOption<List<OpportunityQuotationListResponse>> list(
            @Validated @RequestBody OpportunityQuotationPageRequest request) {
        ConditionFilterUtils.parseCondition(request, FormKey.QUOTATION.getKey());
        boolean parentOwner = relatedResourcePermissionService.isOwner(FormKey.OPPORTUNITY.getKey(),
                request.getOpportunityId(), SessionUtils.getUserId(), OrganizationContext.getOrganizationId())
                && PermissionUtils.hasPermission(PermissionConstants.OPPORTUNITY_MANAGEMENT_READ);
        if (!parentOwner && !PermissionUtils.hasPermission(PermissionConstants.OPPORTUNITY_QUOTATION_READ)) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
        DeptDataPermissionDTO deptDataPermission = dataScopeService.getDeptDataPermission(SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), request.getViewId(),
                PermissionConstants.OPPORTUNITY_QUOTATION_READ);
        if (parentOwner) {
            deptDataPermission = new DeptDataPermissionDTO();
            deptDataPermission.setAll(true);
        }
        return opportunityQuotationService.list(request, OrganizationContext.getOrganizationId(),
                SessionUtils.getUserId(), deptDataPermission, false);
    }

    @PostMapping("/statistic")
    @CsPermission(PermissionConstants.OPPORTUNITY_QUOTATION_READ)
    @Operation(summary = "报价单列表汇总")
    public ListStatisticResponse statistic(@Validated @RequestBody ListStatisticRequest request) {
        ConditionFilterUtils.parseCondition(request, FormKey.QUOTATION.getKey());
        String userId = SessionUtils.getUserId();
        String orgId = OrganizationContext.getOrganizationId();
        DeptDataPermissionDTO permission = dataScopeService.getDeptDataPermission(userId, orgId, request.getViewId(),
                PermissionConstants.OPPORTUNITY_QUOTATION_READ);
        return opportunityQuotationService.statistic(request, userId, orgId, permission);
    }

    //新增
    @PostMapping("/add")
    @CsPermission(PermissionConstants.OPPORTUNITY_QUOTATION_ADD)
    @Operation(summary = "新增报价单")
    public OpportunityQuotation add(@Validated @RequestBody OpportunityQuotationAddRequest request) {
        parentPermissions.checkParent(BusinessModuleField.QUOTATION_OPPORTUNITY, null, request.getOpportunityId());
        return opportunityQuotationService.add(request, OrganizationContext.getOrganizationId(),
                SessionUtils.getUserId());
    }

    //编辑
    @PostMapping("/update")
    @CsPermission(value = PermissionConstants.OPPORTUNITY_QUOTATION_UPDATE, resourceId = "{#request.id}", formType = FormKeyConstants.QUOTATION)
    @Operation(summary = "更新报价单")
    public OpportunityQuotation update(@Validated @RequestBody OpportunityQuotationEditRequest request) {
        parentPermissions.checkParent(BusinessModuleField.QUOTATION_OPPORTUNITY, request.getId(),
                request.getOpportunityId());
        return opportunityQuotationService.update(request, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    //查询详情
    @GetMapping("/get/snapshot/{id}")
    @CsPermission(value = PermissionConstants.OPPORTUNITY_QUOTATION_READ, resourceId = "{#id}", formType = FormKeyConstants.QUOTATION)
    @Operation(summary = "获取报价单快照详情")
    public OpportunityQuotationGetResponse getSnapshot(@PathVariable("id") String id) {
        return opportunityQuotationService.getSnapshot(id, OrganizationContext.getOrganizationId());
    }

    //查询详情
    @GetMapping("/get/{id}")
    @CsPermission(value = PermissionConstants.OPPORTUNITY_QUOTATION_READ, resourceId = "{#id}", formType = FormKeyConstants.QUOTATION)
    @Operation(summary = "获取报价单详情")
    public OpportunityQuotationGetResponse get(@PathVariable("id") String id) {
        return opportunityQuotationService.get(id, OrganizationContext.getOrganizationId());
    }

    @GetMapping("/module/form/snapshot/{id}")
    @CsPermission(value = PermissionConstants.OPPORTUNITY_QUOTATION_READ, resourceId = "{#id}", formType = FormKeyConstants.QUOTATION)
    @Operation(summary = "获取表单快照配置")
    public ModuleFormConfigDTO getFormSnapshot(@PathVariable("id") String id) {
        return opportunityQuotationService.getFormSnapshot(id, OrganizationContext.getOrganizationId());
    }

    //撤销审批
    @GetMapping("/revoke/{id}")
    @Operation(summary = "撤销报价单审批")
    public String revoke(@PathVariable("id") String id) {
        return opportunityQuotationService.revoke(id, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    //作废
    @GetMapping("/voided/{id}")
    @CsPermission(value = PermissionConstants.OPPORTUNITY_QUOTATION_VOIDED, resourceId = "{#id}", formType = FormKeyConstants.QUOTATION)
    @Operation(summary = "作废报价单")
    public void voidQuotation(@PathVariable("id") String id) {
        opportunityQuotationService.voidQuotation(id, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    //批量作废报价单
    @PostMapping("/batch/voided")
    @CsBatchPermission(value = PermissionConstants.OPPORTUNITY_QUOTATION_VOIDED, resourceId = "{#request.ids}", formType = FormKeyConstants.QUOTATION)
    @Operation(summary = "批量作废报价单")
    public BatchAffectReasonResponse batchVoidQuotation(
            @Validated @RequestBody OpportunityQuotationBatchVoidedRequest request) {
        return opportunityQuotationService.batchVoidQuotation(request, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    //审批
    @PostMapping("/approve")
    @CsPermission(value = PermissionConstants.OPPORTUNITY_QUOTATION_APPROVAL, resourceId = "{#request.id}", formType = FormKeyConstants.QUOTATION)
    @Operation(summary = "审批报价单")
    public String approve(@Validated @RequestBody OpportunityQuotationEditRequest request) {
        return opportunityQuotationService.approve(request, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    //批量审批
    @PostMapping("/batch/approve")
    @CsBatchPermission(value = PermissionConstants.OPPORTUNITY_QUOTATION_APPROVAL, resourceId = "{#request.ids}", formType = FormKeyConstants.QUOTATION)
    @Operation(summary = "批量审批报价单")
    public BatchAffectSkipResponse batchApprove(@Validated @RequestBody OpportunityQuotationBatchRequest request) {
        return opportunityQuotationService.batchApprove(request, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    @PostMapping("/batch/update")
    @CsBatchPermission(value = PermissionConstants.OPPORTUNITY_QUOTATION_UPDATE, resourceId = "{#request.ids}", formType = FormKeyConstants.QUOTATION)
    @Operation(summary = "批量更新报价单")
    public BatchAffectReasonResponse batchUpdate(@Validated @RequestBody ResourceBatchEditRequest request) {
        return opportunityQuotationService.batchUpdate(request, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    //删除报价单
    @GetMapping("/delete/{id}")
    @CsPermission(value = PermissionConstants.OPPORTUNITY_QUOTATION_DELETE, resourceId = "{#id}", formType = FormKeyConstants.QUOTATION)
    @Operation(summary = "删除报价单")
    public void delete(@PathVariable("id") String id) {
        opportunityQuotationService.deleteWithApprovalCheck(id, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    @GetMapping("/tab")
    @CsPermission(PermissionConstants.OPPORTUNITY_QUOTATION_READ)
    @Operation(summary = "所有商机报价单和部门商机报价单tab是否显示")
    public ResourceTabEnableDTO getTabEnableConfig() {
        return opportunityQuotationService.getTabEnableConfig(SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    @GetMapping("/download/{id}")
    @CsPermission(value = PermissionConstants.OPPORTUNITY_QUOTATION_DOWNLOAD, resourceId = "{#id}", formType = FormKeyConstants.QUOTATION)
    @Operation(summary = "下载报价单日志记录")
    public void download(@PathVariable("id") String id) {
        opportunityQuotationService.download(id, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

}
