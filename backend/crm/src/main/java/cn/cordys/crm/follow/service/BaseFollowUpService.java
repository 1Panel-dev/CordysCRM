package cn.cordys.crm.follow.service;

import cn.cordys.common.constants.FormKeyConstants;
import cn.cordys.common.constants.InternalUser;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.permission.PermissionUtils;
import cn.cordys.common.permission.RelatedResourcePermissionService;
import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.service.BaseService;
import cn.cordys.common.service.DataScopeService;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.customer.constants.CustomerCollaborationType;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.customer.domain.CustomerCollaboration;
import cn.cordys.crm.customer.service.CustomerCollaborationService;
import cn.cordys.crm.customer.service.PoolCustomerService;
import cn.cordys.crm.follow.constants.FollowUpPlanType;
import cn.cordys.crm.follow.domain.FollowUpRecord;
import cn.cordys.crm.lead.domain.Lead;
import cn.cordys.crm.lead.service.PoolLeadService;
import cn.cordys.crm.system.constants.NotificationConstants;
import cn.cordys.crm.system.utils.MessageTemplateUtils;
import cn.cordys.mybatis.BaseMapper;
import jakarta.annotation.Resource;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.apache.commons.lang3.reflect.FieldUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 跟进计划与记录共用的资源权限校验和通知参数组装。
 */
@Service
@Transactional(rollbackFor = Exception.class)
public class BaseFollowUpService {

    @Resource
    protected BaseService baseService;
    @Resource
    private CustomerCollaborationService customerCollaborationService;
    @Resource
    private DataScopeService dataScopeService;
    @Resource
    protected ResourcePermissionService resourcePermissionService;
    @Resource
    private RelatedResourcePermissionService relatedResourcePermissionService;
    @Resource
    private BaseMapper<Customer> customerMapper;
    @Resource
    private BaseMapper<Lead> leadMapper;
    @Resource
    private PoolCustomerService poolCustomerService;
    @Resource
    private PoolLeadService poolLeadService;

    /**
     * 线索跟进只展示线索名。客户跟进优先展示商机名，取不到时展示客户名。
     */
    protected String getFollowUpName(String type, String customerId, String opportunityId, String leadId) {
        if (Strings.CI.equals(type, FollowUpPlanType.CLUE.name())) {
            return StringUtils.isBlank(leadId) ? null : baseService.getLeadMap(List.of(leadId)).get(leadId);
        }
        if (!Strings.CI.equals(type, FollowUpPlanType.CUSTOMER.name())) {
            return null;
        }
        if (StringUtils.isNotBlank(opportunityId)) {
            String name = baseService.getOpportunityMap(List.of(opportunityId)).get(opportunityId);
            if (StringUtils.isNotBlank(name)) {
                return name;
            }
        }
        return StringUtils.isBlank(customerId) ? null : baseService.getCustomerMap(List.of(customerId)).get(customerId);
    }

    public void checkPermission(String orgId, String userId, String permission, String owner) {
        if (!PermissionUtils.hasPermission(permission)
                || !dataScopeService.hasDataPermission(userId, orgId, owner, permission)) {
            throw new GenericException(Translator.get("no.operation.permission"));
        }
    }

    public boolean hasPermission(String orgId, String userId, String permission, String owner) {
        return PermissionUtils.hasPermission(permission)
                && dataScopeService.hasDataPermission(userId, orgId, owner, permission);
    }

    protected boolean hasFollowDataPermission(String orgId, String userId, String permission, String owner) {
        return StringUtils.isNotBlank(owner)
                && (userId.equals(owner) || dataScopeService.hasDataPermission(userId, orgId, owner, permission));
    }

    protected Customer getFollowCustomer(String customerId, String orgId) {
        Customer customer = customerMapper.selectByPrimaryKey(customerId);
        if (customer == null || !orgId.equals(customer.getOrganizationId())
                || BooleanUtils.isTrue(customer.getInSharedPool())) {
            throw new GenericException(CrmHttpResultCode.DATA_PERMISSION_FORBIDDEN_ERROR);
        }
        return customer;
    }

    protected void checkCustomerFollowWritePermission(String customerId, String userId, String orgId,
            boolean allowJointFollow) {
        checkCustomerFollowWritePermission(customerId, userId, orgId, allowJointFollow, false);
    }

    protected void checkCustomerRecordWritePermission(String customerId, String userId, String orgId) {
        checkCustomerFollowWritePermission(customerId, userId, orgId, true, true);
    }

    private void checkCustomerFollowWritePermission(String customerId, String userId, String orgId,
            boolean allowJointFollow, boolean restrictReadOnlyCollaborator) {
        if (StringUtils.isBlank(customerId)) {
            return;
        }
        Customer customer = getFollowCustomer(customerId, orgId);
        boolean roleAllows = hasFollowDataPermission(orgId, userId, PermissionConstants.CUSTOMER_MANAGEMENT_READ,
                customer.getOwner());
        if (roleAllows && !restrictReadOnlyCollaborator) {
            return;
        }
        List<String> types = customerCollaborationService.selectByCustomerIdAndUserId(customerId, userId).stream()
                .map(CustomerCollaboration::getCollaborationType).toList();
        if (restrictReadOnlyCollaborator && types.contains(CustomerCollaborationType.READ_ONLY.name())) {
            throw new GenericException(CrmHttpResultCode.DATA_PERMISSION_FORBIDDEN_ERROR);
        }
        if (!roleAllows && !types.contains(CustomerCollaborationType.COLLABORATION.name())
                && !(allowJointFollow && types.contains(CustomerCollaborationType.JOINT_FOLLOW.name()))) {
            throw new GenericException(CrmHttpResultCode.DATA_PERMISSION_FORBIDDEN_ERROR);
        }
    }

    public boolean hasCustomerCollaborationPermission(String customerId, String userId, boolean isRead) {
        // 查询协作人信息
        List<CustomerCollaboration> collaborations = customerCollaborationService.selectByCustomerId(customerId);

        List<CustomerCollaboration> userList = collaborations.stream()
                .filter(collaboration -> Strings.CS.equals(collaboration.getUserId(), userId))
                .toList();

        if (CollectionUtils.isNotEmpty(userList)) {
            if (isRead) {
                // 如果是查看权限，只要是协作人就有权限
                return true;
            } else {
                // 如果是编辑权限，需要判断协作类型是否为协作
                for (CustomerCollaboration customerCollaboration : userList) {
                    if (Strings.CS.equalsAny(customerCollaboration.getCollaborationType(),
                            CustomerCollaborationType.COLLABORATION.name(),
                            CustomerCollaborationType.JOINT_FOLLOW.name())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * 详情可由跟进自身或任一关联业务资源的数据权限读取；两者均不满足时拒绝访问。
     */
    public void checkRelatedReadPermission(FollowUpRecord record, String orgId, String userId,
            String followPermission, String followFormType) {
        if (record == null) {
            throw new GenericException(CrmHttpResultCode.NOT_FOUND);
        }
        if (Strings.CI.equals(userId, InternalUser.ADMIN.getValue())) {
            return;
        }
        resourcePermissionService.checkPermission(followPermission);
        if (hasResourceReadPermission(followPermission, record.getId(), followFormType, userId, orgId)) {
            return;
        }
        relatedResourcePermissionService.checkIsolatedData(followFormType, record.getId(), userId, orgId);
        if (hasLeadReadPermission(record.getClueId(), userId, orgId)
                || hasCustomerReadPermission(record.getCustomerId(), userId, orgId)
                || hasResourceReadPermission(PermissionConstants.OPPORTUNITY_MANAGEMENT_READ,
                        record.getOpportunityId(), FormKeyConstants.OPPORTUNITY, userId, orgId)) {
            return;
        }
        throw new GenericException(CrmHttpResultCode.FORBIDDEN);
    }

    private boolean hasResourceReadPermission(String permission, String resourceId, String formType, String userId,
            String orgId) {
        if (StringUtils.isBlank(resourceId)) {
            return false;
        }
        try {
            resourcePermissionService.checkResourcePermission(permission, resourceId, formType, userId, orgId);
            return true;
        } catch (GenericException exception) {
            return false;
        }
    }

    private boolean hasLeadReadPermission(String leadId, String userId, String orgId) {
        if (StringUtils.isBlank(leadId)) {
            return false;
        }
        Lead lead = leadMapper.selectByPrimaryKey(leadId);
        if (lead == null || !Strings.CS.equals(lead.getOrganizationId(), orgId)) {
            return false;
        }
        if (!BooleanUtils.isTrue(lead.getInSharedPool())) {
            return hasResourceReadPermission(PermissionConstants.LEAD_MANAGEMENT_READ, leadId,
                    FormKeyConstants.LEAD, userId, orgId);
        }
        try {
            poolLeadService.checkPoolMember(lead.getPoolId(), userId, orgId);
            return true;
        } catch (GenericException exception) {
            return false;
        }
    }

    private boolean hasCustomerReadPermission(String customerId, String userId, String orgId) {
        if (StringUtils.isBlank(customerId)) {
            return false;
        }
        Customer customer = customerMapper.selectByPrimaryKey(customerId);
        if (customer == null || !Strings.CS.equals(customer.getOrganizationId(), orgId)) {
            return false;
        }
        if (!BooleanUtils.isTrue(customer.getInSharedPool())) {
            return hasResourceReadPermission(PermissionConstants.CUSTOMER_MANAGEMENT_READ, customerId,
                    FormKeyConstants.CUSTOMER, userId, orgId) || hasCustomerCollaborationPermission(customerId, userId, true);
        }
        return poolCustomerService.hasPoolMember(customer.getPoolId(), userId, orgId) || hasCustomerCollaborationPermission(customerId, userId, true);
    }

    /**
     * 跟进记录/计划关联对象类型(客户/线索/商机)对应的模板参数 ${type}。
     * 仅客户跟进允许使用商机类型，避免线索跟进残留的商机 ID 影响通知。
     */
    protected Map<String, Object> relatedTypeParam(String type, String customerId, String opportunityId, String leadId) {
        String module;
        if (Strings.CI.equals(type, FollowUpPlanType.CLUE.name()) && StringUtils.isNotBlank(leadId)) {
            module = NotificationConstants.Module.CLUE;
        } else if (Strings.CI.equals(type, FollowUpPlanType.CUSTOMER.name())
                && StringUtils.isNotBlank(opportunityId)) {
            module = NotificationConstants.Module.OPPORTUNITY;
        } else if (Strings.CI.equals(type, FollowUpPlanType.CUSTOMER.name()) && StringUtils.isNotBlank(customerId)) {
            module = NotificationConstants.Module.CUSTOMER;
        } else {
            return null;
        }
        String label = MessageTemplateUtils.getModuleMap().get(module);
        return Map.of("type", StringUtils.defaultIfBlank(label, module));
    }

    /**
     * 仅为通知追加关联资源名称，保留请求的原始字段列表。名称为空时沿用原值。
     */
    protected List<BaseModuleFieldValue> withResourceName(List<BaseModuleFieldValue> moduleFields,
            String resourceName) {
        if (StringUtils.isBlank(resourceName)) {
            return moduleFields;
        }
        List<BaseModuleFieldValue> fields = moduleFields == null ? new ArrayList<>() : new ArrayList<>(moduleFields);
        fields.add(new BaseModuleFieldValue("name", resourceName));
        return fields;
    }

    /**
     * 构建消息通知的新旧值映射：先反射读取实体全部字段，再用自定义字段值覆盖(如注入的 name)。
     * 与公共发送入口内部取值口径一致，供跟进通知自行组装 NoticeSendContext 时传入 paramMap。
     */
    protected Map<String, Object> buildNoticeValues(Object entity, List<BaseModuleFieldValue> fields) {
        Map<String, Object> values = new HashMap<>();
        if (entity != null) {
            for (Field field : FieldUtils.getAllFields(entity.getClass())) {
                try {
                    values.put(field.getName(), FieldUtils.readField(field, entity, true));
                } catch (IllegalAccessException ignore) {
                    // 读取失败忽略该字段，不影响通知发送
                }
            }
        }
        if (CollectionUtils.isNotEmpty(fields)) {
            fields.forEach(fieldValue -> values.put(fieldValue.getFieldId(), fieldValue.getFieldValue()));
        }
        return values;
    }

    protected String objToStr(Object value) {
        return value == null ? null : value.toString();
    }
}
