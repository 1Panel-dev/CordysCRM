package cn.cordys.common.permission;

import cn.cordys.common.constants.BusinessModuleField;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.exception.GenericException;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.customer.constants.CustomerCollaborationType;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.customer.domain.CustomerCollaboration;
import cn.cordys.crm.customer.service.CustomerCollaborationService;
import cn.cordys.crm.system.dto.field.DatasourceField;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.mapper.ExtStatisticMapper;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.security.SessionUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ParentResourcePermissionServiceTest {

    @Mock
    private ResourcePermissionService permissions;
    @Mock
    private ExtStatisticMapper fields;
    @Mock
    private ModuleFormCacheService forms;
    @Mock
    private BaseMapper<Customer> customerMapper;
    @Mock
    private CustomerCollaborationService collaborations;
    @InjectMocks
    private ParentResourcePermissionService service;
    private MockedStatic<SessionUtils> session;
    private MockedStatic<OrganizationContext> organization;

    @BeforeEach
    void setUp() {
        session = mockStatic(SessionUtils.class);
        organization = mockStatic(OrganizationContext.class);
        session.when(SessionUtils::getUserId).thenReturn("u");
        organization.when(OrganizationContext::getOrganizationId).thenReturn("org");
    }

    @AfterEach
    void tearDown() {
        session.close();
        organization.close();
    }

    @ParameterizedTest
    @EnumSource(value = BusinessModuleField.class, names = { "CUSTOMER_CONTACT_CUSTOMER", "OPPORTUNITY_CUSTOMER_NAME",
            "CONTRACT_CUSTOMER_NAME", "ORDER_CUSTOMER" })
    void customerRequiresRoleScopeOrActiveWriteCollaboration(BusinessModuleField relation) {
        Customer customer = new Customer();
        customer.setOrganizationId("org");
        when(customerMapper.selectByPrimaryKey("customer")).thenReturn(customer);
        CustomerCollaboration member = new CustomerCollaboration();
        member.setCollaborationType(CustomerCollaborationType.READ_ONLY.name());
        when(collaborations.selectByCustomerIdAndUserId("customer", "u")).thenReturn(List.of(member));
        assertThrows(GenericException.class, () -> service.checkParent(relation, null, "customer"));
        member.setCollaborationType(CustomerCollaborationType.COLLABORATION.name());
        service.checkParent(relation, null, "customer");
        verify(permissions).checkResourcePermissionWithoutApprovalTask(PermissionConstants.CUSTOMER_MANAGEMENT_READ,
                "customer", FormKey.CUSTOMER.getKey(), "u", "org");
        customer.setInSharedPool(true);
        assertThrows(GenericException.class, () -> service.checkParent(relation, null, "customer"));
    }

    @Test
    void unchangedCustomerAndPartialEditsDoNotRequireFreshParentAccess() {
        when(fields.selectBusinessFieldValue("sales_order", "customer_id", "order")).thenReturn("customer");
        service.checkParent(BusinessModuleField.ORDER_CUSTOMER, "order", "customer");
        service.checkParent(BusinessModuleField.ORDER_CONTRACT, "order", null);
        verifyNoInteractions(permissions, customerMapper, collaborations);
    }

    @Test
    void changingQuotationChecksNewOpportunityWithoutChildTaskGrant() {
        when(fields.selectBusinessFieldValue("opportunity_quotation", "opportunity_id", "quote")).thenReturn("old");
        service.checkParent(BusinessModuleField.QUOTATION_OPPORTUNITY, "quote", "new");
        verify(permissions).checkResourcePermissionWithoutApprovalTask(PermissionConstants.OPPORTUNITY_MANAGEMENT_READ,
                "new", FormKey.OPPORTUNITY.getKey(), "u", "org");
    }

    @ParameterizedTest
    @EnumSource(value = FormKey.class, names = { "CONTRACT_PAYMENT_PLAN", "CONTRACT_PAYMENT_RECORD", "INVOICE" })
    void contractFieldUsesServerConfigurationAndChecksOrganizationBeforeScope(FormKey form) {
        var field = new DatasourceField();
        field.setInternalKey(form.getKey() + "Contract");
        field.setId("field");
        field.setDataSourceType("CONTRACT");
        var config = new ModuleFormConfigDTO();
        config.setFields(List.of(field));
        when(forms.getConfig(form.getKey(), "org")).thenReturn(config);
        when(fields.selectBusinessFieldValue("contract", "organization_id", "contract")).thenReturn("other", "org");
        var values = List.of(new BaseModuleFieldValue("field", "contract"));
        assertThrows(GenericException.class, () -> service.checkContractField(form, null, values));
        verifyNoInteractions(permissions);
        service.checkContractField(form, "id", values);
        verify(permissions).checkResourcePermissionWithoutApprovalTask(PermissionConstants.CONTRACT_READ, "contract",
                FormKey.CONTRACT.getKey(), "u", "org");
    }
}
