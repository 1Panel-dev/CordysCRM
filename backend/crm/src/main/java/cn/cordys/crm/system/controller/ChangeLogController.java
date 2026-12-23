package cn.cordys.crm.system.controller;

import cn.cordys.common.constants.FormKeyConstants;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.permission.CsPermission;
import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.system.dto.response.ChangeLogResponse;
import cn.cordys.crm.system.service.ChangeLogService;
import cn.cordys.security.SessionUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 详情页变更记录接口。
 * <p>
 * 按父表单分别声明入口，使 {@link CsPermission} 能在查询前完成资源级权限校验。
 * 自定义表单入口使用表单 ID 作为路径变量，与内置表单字面路径不冲突。
 * </p>
 */
@RestController
@RequestMapping("/change/log")
@Tag(name = "变更记录")
public class ChangeLogController {

    @Resource
    private ChangeLogService changeLogService;
    @Resource
    private ResourcePermissionService resourcePermissionService;

    @PostMapping("/customer/{resourceId}/list")
    @CsPermission(value = PermissionConstants.CUSTOMER_MANAGEMENT_READ, resourceId = "{#resourceId}",
            formType = FormKeyConstants.CUSTOMER, allowChangeLogMention = true)
    @Operation(summary = "获取客户变更记录")
    public List<ChangeLogResponse> customerList(@PathVariable String resourceId) {
        return list(FormKeyConstants.CUSTOMER, resourceId);
    }

    @PostMapping("/clue/{resourceId}/list")
    @CsPermission(value = PermissionConstants.LEAD_MANAGEMENT_READ, resourceId = "{#resourceId}",
            formType = FormKeyConstants.LEAD, allowChangeLogMention = true)
    @Operation(operationId = "clueList", summary = "获取线索变更记录")
    public List<ChangeLogResponse> leadList(@PathVariable String resourceId) {
        return list(FormKeyConstants.LEAD, resourceId);
    }

    @PostMapping("/opportunity/{resourceId}/list")
    @CsPermission(value = PermissionConstants.OPPORTUNITY_MANAGEMENT_READ, resourceId = "{#resourceId}",
            formType = FormKeyConstants.OPPORTUNITY, allowChangeLogMention = true)
    @Operation(summary = "获取商机变更记录")
    public List<ChangeLogResponse> opportunityList(@PathVariable String resourceId) {
        return list(FormKeyConstants.OPPORTUNITY, resourceId);
    }

    @PostMapping("/quotation/{resourceId}/list")
    @CsPermission(value = PermissionConstants.OPPORTUNITY_QUOTATION_READ, resourceId = "{#resourceId}",
            formType = FormKeyConstants.QUOTATION, allowChangeLogMention = true)
    @Operation(summary = "获取报价单变更记录")
    public List<ChangeLogResponse> quotationList(@PathVariable String resourceId) {
        return list(FormKeyConstants.QUOTATION, resourceId);
    }

    @PostMapping("/contact/{resourceId}/list")
    @CsPermission(value = PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_READ, resourceId = "{#resourceId}", formType = FormKeyConstants.CONTACT)
    @Operation(summary = "获取联系人变更记录")
    public List<ChangeLogResponse> contactList(@PathVariable String resourceId) {
        return list(FormKeyConstants.CONTACT, resourceId);
    }

    @PostMapping("/contract/{resourceId}/list")
    @CsPermission(value = PermissionConstants.CONTRACT_READ, resourceId = "{#resourceId}",
            formType = FormKeyConstants.CONTRACT, allowChangeLogMention = true)
    @Operation(summary = "获取合同变更记录")
    public List<ChangeLogResponse> contractList(@PathVariable String resourceId) {
        return list(FormKeyConstants.CONTRACT, resourceId);
    }

    @PostMapping("/contractPaymentPlan/{resourceId}/list")
    @CsPermission(value = PermissionConstants.CONTRACT_PAYMENT_PLAN_READ, resourceId = "{#resourceId}", formType = FormKeyConstants.CONTRACT_PAYMENT_PLAN)
    @Operation(summary = "获取合同回款计划变更记录")
    public List<ChangeLogResponse> contractPaymentPlanList(@PathVariable String resourceId) {
        return list(FormKeyConstants.CONTRACT_PAYMENT_PLAN, resourceId);
    }

    @PostMapping("/contractPaymentRecord/{resourceId}/list")
    @CsPermission(value = PermissionConstants.CONTRACT_PAYMENT_RECORD_READ, resourceId = "{#resourceId}", formType = FormKeyConstants.CONTRACT_PAYMENT_RECORD)
    @Operation(summary = "获取回款记录变更记录")
    public List<ChangeLogResponse> contractPaymentRecordList(@PathVariable String resourceId) {
        return list(FormKeyConstants.CONTRACT_PAYMENT_RECORD, resourceId);
    }

    @PostMapping("/invoice/{resourceId}/list")
    @CsPermission(value = PermissionConstants.CONTRACT_INVOICE_READ, resourceId = "{#resourceId}",
            formType = FormKeyConstants.INVOICE, allowChangeLogMention = true)
    @Operation(summary = "获取发票变更记录")
    public List<ChangeLogResponse> invoiceList(@PathVariable String resourceId) {
        return list(FormKeyConstants.INVOICE, resourceId);
    }

    @PostMapping("/order/{resourceId}/list")
    @CsPermission(value = PermissionConstants.ORDER_READ, resourceId = "{#resourceId}",
            formType = FormKeyConstants.ORDER, allowChangeLogMention = true)
    @Operation(summary = "获取订单变更记录")
    public List<ChangeLogResponse> orderList(@PathVariable String resourceId) {
        return list(FormKeyConstants.ORDER, resourceId);
    }

    @PostMapping("/{customFormId}/{resourceId}/list")
    @Operation(summary = "获取自定义表单数据变更记录")
    public List<ChangeLogResponse> customFormList(@PathVariable String customFormId,
            @PathVariable String resourceId) {
        resourcePermissionService.checkCustomFormChangeLogPermission(customFormId, resourceId, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
        return list(customFormId, resourceId);
    }

    private List<ChangeLogResponse> list(String formKey, String resourceId) {
        return changeLogService.list(formKey, resourceId, OrganizationContext.getOrganizationId());
    }
}
