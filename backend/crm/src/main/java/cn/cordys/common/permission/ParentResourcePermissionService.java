package cn.cordys.common.permission;

import cn.cordys.common.constants.BusinessModuleField;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.util.CaseFormatUtils;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.customer.constants.CustomerCollaborationType;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.customer.service.CustomerCollaborationService;
import cn.cordys.crm.system.constants.FieldSourceType;
import cn.cordys.crm.system.dto.field.DatasourceField;
import cn.cordys.crm.system.mapper.ExtStatisticMapper;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.security.SessionUtils;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 校验录入时由用户选择的父记录。仅校验新建立的关联，已有子记录的编辑权限由各自入口校验。
 */
@Service
public class ParentResourcePermissionService {

    @Resource
    private ResourcePermissionService permissions;
    @Resource
    private ExtStatisticMapper fields;
    @Resource
    private ModuleFormCacheService forms;
    @Resource
    private BaseMapper<Customer> customerMapper;
    @Resource
    private CustomerCollaborationService collaborations;

    /**
     * 新增时传空的子记录 ID。修改时从持久化记录判断是否换绑，避免影响未变更关联的审批编辑。
     */
    public void checkParent(BusinessModuleField relation, String childId, String parentId) {
        if (StringUtils.isBlank(parentId)) {
            return;
        }
        if (StringUtils.isNotBlank(childId)) {
            String table = FieldSourceType.valueOf(FormKey.ofKey(relation.getFormKey()).name()).getTableName();
            String column = CaseFormatUtils.camelToUnderscore(relation.getBusinessKey());
            if (parentId.equals(fields.selectBusinessFieldValue(table, column, childId))) {
                return;
            }
        }

        String userId = SessionUtils.getUserId();
        String orgId = OrganizationContext.getOrganizationId();
        switch (relation) {
        case CUSTOMER_CONTACT_CUSTOMER, OPPORTUNITY_CUSTOMER_NAME, CONTRACT_CUSTOMER_NAME, ORDER_CUSTOMER ->
            checkCustomer(parentId, userId, orgId);
        case QUOTATION_OPPORTUNITY -> permissions.checkResourcePermissionWithoutApprovalTask(
                PermissionConstants.OPPORTUNITY_MANAGEMENT_READ, parentId, FormKey.OPPORTUNITY.getKey(), userId, orgId);
        case ORDER_CONTRACT -> checkContract(parentId, userId, orgId);
        default -> throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
    }

    /**
     * 回款和发票的合同已迁移到字段表。按本组织实际表单识别合同字段，不使用请求中的表单快照。
     */
    public void checkContractField(FormKey form, String childId, List<BaseModuleFieldValue> values) {
        if (values == null || values.isEmpty()) {
            return;
        }
        String orgId = OrganizationContext.getOrganizationId();
        var config = forms.getConfig(form.getKey(), orgId);
        if (config == null || config.getFields() == null) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
        String key = form.getKey() + "Contract";
        Set<String> contractFields = config.getFields().stream()
                .filter(field -> key.equals(field.getInternalKey()) && field instanceof DatasourceField source
                        && FormKey.CONTRACT.getKey().equalsIgnoreCase(source.getDataSourceType()))
                .map(field -> field.getId())
                .collect(Collectors.toSet());
        for (var value : values) {
            if (value == null || !contractFields.contains(value.getFieldId()) || !value.valid()) {
                continue;
            }
            String contractId = value.getFieldValue().toString();
            if (StringUtils.isBlank(childId)
                    || !contractId.equals(previousContract(form, childId, value.getFieldId()))) {
                checkContract(contractId, SessionUtils.getUserId(), orgId);
            }
        }
    }

    private String previousContract(FormKey form, String childId, String fieldId) {
        String table = switch (form) {
        case CONTRACT_PAYMENT_PLAN -> FieldSourceType.PAYMENT_PLAN.getTableName();
        case CONTRACT_PAYMENT_RECORD -> FieldSourceType.CONTRACT_PAYMENT_RECORD.getTableName();
        case INVOICE -> FieldSourceType.INVOICE.getTableName();
        default -> throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        };
        return fields.selectFieldValue(table + "_field", table + "_field_blob", fieldId, childId, false);
    }

    private void checkContract(String contractId, String userId, String orgId) {
        if (StringUtils.isBlank(orgId) || !orgId.equals(fields.selectBusinessFieldValue(
                FieldSourceType.CONTRACT.getTableName(), "organization_id", contractId))) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
        permissions.checkResourcePermissionWithoutApprovalTask(PermissionConstants.CONTRACT_READ, contractId,
                FormKey.CONTRACT.getKey(), userId, orgId);
    }

    private void checkCustomer(String customerId, String userId, String orgId) {
        Customer customer = customerMapper.selectByPrimaryKey(customerId);
        if (customer == null || StringUtils.isBlank(orgId) || !orgId.equals(customer.getOrganizationId())
                || Boolean.TRUE.equals(customer.getInSharedPool())) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
        String permission = PermissionConstants.CUSTOMER_MANAGEMENT_READ;
        if (permissions.hasRoleResourcePermission(permission, customerId, FormKey.CUSTOMER.getKey(), userId, orgId)) {
            return;
        }

        // 与客户选择器一致，只有有效的协作或共同跟进关系可以补充角色范围。
        permissions.checkPermission(permission);
        boolean allowed = collaborations.selectByCustomerIdAndUserId(customerId, userId).stream()
                .anyMatch(member -> CustomerCollaborationType.COLLABORATION.name().equals(member.getCollaborationType())
                        || CustomerCollaborationType.JOINT_FOLLOW.name().equals(member.getCollaborationType()));
        if (!allowed) {
            throw new GenericException(CrmHttpResultCode.DATA_PERMISSION_FORBIDDEN_ERROR);
        }
        permissions.checkResourcePermissionWithoutApprovalTask(permission, customerId, FormKey.CUSTOMER.getKey(),
                userId, orgId);
    }
}
