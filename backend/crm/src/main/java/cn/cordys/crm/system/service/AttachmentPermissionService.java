package cn.cordys.crm.system.service;

import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.permission.RelatedResourcePermissionService;
import cn.cordys.common.permission.ResourceAccessContextProvider;
import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.approval.domain.ApprovalComment;
import cn.cordys.crm.approval.domain.ApprovalInstance;
import cn.cordys.crm.approval.mapper.ExtApprovalCommentMapper;
import cn.cordys.crm.approval.mapper.ExtApprovalTaskMapper;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.customer.service.PoolCustomerService;
import cn.cordys.crm.follow.domain.FollowUpPlan;
import cn.cordys.crm.follow.domain.FollowUpRecord;
import cn.cordys.crm.form.domain.CustomFormData;
import cn.cordys.crm.form.service.CustomFormDataService;
import cn.cordys.crm.lead.domain.Lead;
import cn.cordys.crm.lead.service.PoolLeadService;
import cn.cordys.crm.product.domain.ProductPrice;
import cn.cordys.crm.system.domain.Attachment;
import cn.cordys.crm.system.mapper.ExtAttachmentMapper;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.security.SessionUtils;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 附件沿用所属业务数据的查看权限，审批附件额外允许历史经办人访问。
 */
@Service
public class AttachmentPermissionService {

    @Resource
    private ExtAttachmentMapper extAttachmentMapper;
    @Resource
    private BaseMapper<ApprovalComment> approvalCommentMapper;
    @Resource
    private ExtApprovalTaskMapper extApprovalTaskMapper;
    @Resource
    private ExtApprovalCommentMapper extApprovalCommentMapper;
    @Resource
    private List<ResourceAccessContextProvider> contextProviders;
    @Resource
    private ResourcePermissionService resourcePermissionService;
    @Resource
    private RelatedResourcePermissionService relatedResourcePermissionService;
    @Resource
    private BaseMapper<Customer> customerMapper;
    @Resource
    private BaseMapper<Lead> leadMapper;
    @Resource
    private BaseMapper<FollowUpRecord> followUpRecordMapper;
    @Resource
    private BaseMapper<FollowUpPlan> followUpPlanMapper;
    @Resource
    private BaseMapper<ProductPrice> productPriceMapper;
    @Resource
    private BaseMapper<CustomFormData> customFormDataMapper;
    @Resource
    private PoolCustomerService poolCustomerService;
    @Resource
    private PoolLeadService poolLeadService;
    @Resource
    private CustomFormDataService customFormDataService;

    public void checkPermission(Attachment attachment) {
        checkPermission(attachment, false);
    }

    /**
     * 预览和下载时额外允许有效被@用户读取评论附件、会话所有者读取自己上传的 AI 对话附件。
     */
    public void checkReadPermission(Attachment attachment) {
        checkPermission(attachment, true);
    }

    private void checkPermission(Attachment attachment, boolean readOnly) {
        String userId = SessionUtils.getUserId();
        String orgId = OrganizationContext.getOrganizationId();
        if (attachment == null || StringUtils.isAnyBlank(userId, orgId, attachment.getResourceId())
                || !orgId.equals(attachment.getOrganizationId())) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }

        String resourceId = attachment.getResourceId();
        ApprovalComment comment = approvalCommentMapper.selectByPrimaryKey(resourceId);
        if (comment != null) {
            if (!orgId.equals(comment.getOrganizationId()) || StringUtils.isBlank(comment.getResourceId())) {
                throw new GenericException(CrmHttpResultCode.FORBIDDEN);
            }
            resourceId = comment.getResourceId();
            if ((extApprovalTaskMapper.existsResourceParticipant(resourceId, userId, orgId)
                    || (readOnly && extApprovalCommentMapper.existsMention(resourceId, userId, orgId)))
                    && passesApprovalIsolationCheck(resourceId, userId, orgId)) {
                return;
            }
        } else if (readOnly && userId.equals(attachment.getCreateUser())
                && extAttachmentMapper.existsOwnedAgentConversation(resourceId, userId, orgId)) {
            // 对话附件的 resourceId 是会话 ID。仅凭上传人身份不能放行其他业务附件。
            return;
        } else if (extApprovalTaskMapper.existsAttachmentParticipant(attachment.getId(), resourceId, userId, orgId)
                && passesApprovalIsolationCheck(resourceId, userId, orgId)) {
            return;
        }
        checkBusinessPermission(resourceId, userId, orgId);
    }

    private boolean passesApprovalIsolationCheck(String resourceId, String userId, String orgId) {
        ApprovalInstance instance = extApprovalCommentMapper.selectLatestInstance(resourceId, orgId);
        return instance == null || !relatedResourcePermissionService.isIsolatedData(instance.getType(), resourceId,
                userId, orgId);
    }

    void checkBusinessPermission(String resourceId, String userId, String orgId) {
        for (ResourceAccessContextProvider provider : contextProviders) {
            if (provider.getAccessContext(resourceId, orgId) == null) {
                continue;
            }
            FormKey formKey = FormKey.ofKey(provider.getFormType());
            if (formKey == null) {
                throw new GenericException(CrmHttpResultCode.FORBIDDEN);
            }
            switch (formKey) {
            case CUSTOMER -> checkCustomer(resourceId, userId, orgId);
            case CLUE -> checkLead(resourceId, userId, orgId);
            case FOLLOW_RECORD -> checkFollowRecord(resourceId, userId, orgId);
            case FOLLOW_PLAN -> checkFollowPlan(resourceId, userId, orgId);
            default -> resourcePermissionService.checkResourcePermissionWithoutApprovalTask(
                    getReadPermission(formKey), resourceId, provider.getFormType(), userId, orgId);
            }
            return;
        }

        ProductPrice price = productPriceMapper.selectByPrimaryKey(resourceId);
        if (price != null) {
            if (!orgId.equals(price.getOrganizationId())) {
                throw new GenericException(CrmHttpResultCode.FORBIDDEN);
            }
            if (!relatedResourcePermissionService.hasRelatedReadPermission(
                    FormKey.PRICE.getKey(), resourceId, userId, orgId)) {
                resourcePermissionService.checkPermission(PermissionConstants.PRICE_READ);
            }
            return;
        }
        CustomFormData data = customFormDataMapper.selectByPrimaryKey(resourceId);
        if (data != null && orgId.equals(data.getOrganizationId())) {
            if (!relatedResourcePermissionService.hasRelatedReadPermission(
                    data.getCustomFormId(), resourceId, userId, orgId)) {
                resourcePermissionService.checkPermission(PermissionConstants.CUSTOM_FORM_READ);
            }
            if (customFormDataService.hasViewPermission(resourceId, userId, orgId)) {
                return;
            }
        }
        throw new GenericException(CrmHttpResultCode.FORBIDDEN);
    }

    private void checkFollowPlan(String resourceId, String userId, String orgId) {
        FollowUpPlan plan = followUpPlanMapper.selectByPrimaryKey(resourceId);
        if (plan == null || !orgId.equals(plan.getOrganizationId())) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
        resourcePermissionService.checkResourcePermissionWithoutApprovalTask(
                PermissionConstants.FOLLOW_PLAN_READ, resourceId, FormKey.FOLLOW_PLAN.getKey(), userId, orgId);
    }

    private void checkFollowRecord(String resourceId, String userId, String orgId) {
        FollowUpRecord record = followUpRecordMapper.selectByPrimaryKey(resourceId);
        if (record == null || !orgId.equals(record.getOrganizationId())) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
        resourcePermissionService.checkResourcePermissionWithoutApprovalTask(
                PermissionConstants.FOLLOW_RECORD_READ, resourceId, FormKey.FOLLOW_RECORD.getKey(), userId, orgId);
    }

    private void checkCustomer(String resourceId, String userId, String orgId) {
        Customer customer = customerMapper.selectByPrimaryKey(resourceId);
        if (customer == null || !orgId.equals(customer.getOrganizationId())) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
        if (Boolean.TRUE.equals(customer.getInSharedPool())) {
            resourcePermissionService.checkPermission(PermissionConstants.CUSTOMER_MANAGEMENT_POOL_READ);
            if (!poolCustomerService.hasPoolMember(customer.getPoolId(), userId, orgId)) {
                throw new GenericException(CrmHttpResultCode.FORBIDDEN);
            }
            return;
        }
        resourcePermissionService.checkResourcePermissionWithoutApprovalTask(
                PermissionConstants.CUSTOMER_MANAGEMENT_READ, resourceId, FormKey.CUSTOMER.getKey(), userId, orgId);
    }

    private void checkLead(String resourceId, String userId, String orgId) {
        Lead lead = leadMapper.selectByPrimaryKey(resourceId);
        if (lead == null || !orgId.equals(lead.getOrganizationId())) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
        if (Boolean.TRUE.equals(lead.getInSharedPool())) {
            resourcePermissionService.checkPermission(PermissionConstants.LEAD_MANAGEMENT_POOL_READ);
            poolLeadService.checkPoolMember(lead.getPoolId(), userId, orgId);
            return;
        }
        resourcePermissionService.checkResourcePermissionWithoutApprovalTask(
                PermissionConstants.LEAD_MANAGEMENT_READ, resourceId, FormKey.CLUE.getKey(), userId, orgId);
    }

    private String getReadPermission(FormKey formKey) {
        return switch (formKey) {
        case CONTACT -> PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_READ;
        case OPPORTUNITY -> PermissionConstants.OPPORTUNITY_MANAGEMENT_READ;
        case PRODUCT -> PermissionConstants.PRODUCT_MANAGEMENT_READ;
        case PRICE -> PermissionConstants.PRICE_READ;
        case QUOTATION -> PermissionConstants.OPPORTUNITY_QUOTATION_READ;
        case CONTRACT -> PermissionConstants.CONTRACT_READ;
        case INVOICE -> PermissionConstants.CONTRACT_INVOICE_READ;
        case CONTRACT_PAYMENT_PLAN -> PermissionConstants.CONTRACT_PAYMENT_PLAN_READ;
        case CONTRACT_PAYMENT_RECORD -> PermissionConstants.CONTRACT_PAYMENT_RECORD_READ;
        case ORDER -> PermissionConstants.ORDER_READ;
        default -> throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        };
    }
}
