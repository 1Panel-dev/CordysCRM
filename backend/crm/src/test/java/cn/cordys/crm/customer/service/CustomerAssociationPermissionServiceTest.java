package cn.cordys.crm.customer.service;

import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.service.DataScopeService;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.approval.constants.ApprovalStatus;
import cn.cordys.crm.customer.controller.CustomerCollaborationController;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.customer.domain.CustomerCollaboration;
import cn.cordys.crm.customer.domain.CustomerRelation;
import cn.cordys.crm.customer.dto.request.CustomerCollaborationAddRequest;
import cn.cordys.crm.customer.dto.request.CustomerCollaborationUpdateRequest;
import cn.cordys.crm.customer.mapper.ExtCustomerCollaborationMapper;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.security.SessionUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyList;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CustomerAssociationPermissionServiceTest {
    private final CustomerAssociationPermissionService service = new CustomerAssociationPermissionService();
    @SuppressWarnings("unchecked")
    private final BaseMapper<CustomerCollaboration> collaborations = mock(BaseMapper.class);
    @SuppressWarnings("unchecked")
    private final BaseMapper<CustomerRelation> relations = mock(BaseMapper.class);
    @SuppressWarnings("unchecked")
    private final BaseMapper<Customer> customers = mock(BaseMapper.class);
    private final ResourcePermissionService permissions = mock(ResourcePermissionService.class);
    private final DataScopeService dataScope = mock(DataScopeService.class);
    private final ExtCustomerCollaborationMapper collaborationWrites = mock(ExtCustomerCollaborationMapper.class);
    private MockedStatic<SessionUtils> session;
    private MockedStatic<OrganizationContext> organization;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "collaborationMapper", collaborations);
        ReflectionTestUtils.setField(service, "relationMapper", relations);
        ReflectionTestUtils.setField(service, "customerMapper", customers);
        ReflectionTestUtils.setField(service, "resourcePermissionService", permissions);
        ReflectionTestUtils.setField(service, "dataScopeService", dataScope);
        session = mockStatic(SessionUtils.class);
        organization = mockStatic(OrganizationContext.class);
        session.when(SessionUtils::getUserId).thenReturn("sales");
        organization.when(OrganizationContext::getOrganizationId).thenReturn("org");
    }

    @AfterEach
    void tearDown() {
        session.close();
        organization.close();
    }

    @Test
    void collaborationAddRequiresSameOrganizationAndCustomerRoleDataScope() {
        CustomerCollaborationController controller = new CustomerCollaborationController();
        CustomerCollaborationService mutations = mock(CustomerCollaborationService.class);
        ReflectionTestUtils.setField(controller, "associationPermissionService", service);
        ReflectionTestUtils.setField(controller, "customerCollaborationService", mutations);
        CustomerCollaborationAddRequest request = new CustomerCollaborationAddRequest();
        request.setCustomerId("customer");
        Customer customer = customer("customer", "other-sales");
        customer.setOrganizationId("other-org");
        when(customers.selectByPrimaryKey("customer")).thenReturn(customer);
        assertEquals(CrmHttpResultCode.FORBIDDEN,
                assertThrows(GenericException.class, () -> controller.add(request)).getErrorCode());
        customer.setOrganizationId("org");
        assertEquals(CrmHttpResultCode.DATA_PERMISSION_FORBIDDEN_ERROR,
                assertThrows(GenericException.class, () -> controller.add(request)).getErrorCode());
        verify(mutations, never()).add(any(), any(), any());

        when(dataScope.hasDataPermission("sales", "org", "other-sales",
                PermissionConstants.CUSTOMER_MANAGEMENT_UPDATE)).thenReturn(true);
        controller.add(request);
        verify(mutations).add(request, "sales", "org");
    }

    @Test
    void collaborationDeleteChecksPersistedCustomerId() {
        CustomerCollaboration collaboration = new CustomerCollaboration();
        collaboration.setId("collaboration");
        collaboration.setCustomerId("customer");
        when(collaborations.selectByPrimaryKey("collaboration")).thenReturn(collaboration);
        Customer customer = customer("customer", "other-sales");
        customer.setApprovalStatus(ApprovalStatus.APPROVING.name());
        when(customers.selectByPrimaryKey("customer")).thenReturn(customer);
        when(dataScope.hasDataPermission("sales", "org", "other-sales",
                PermissionConstants.CUSTOMER_MANAGEMENT_UPDATE)).thenReturn(true);
        CustomerCollaborationService mutations = mutations();
        mutations.delete("collaboration");
        var order = inOrder(collaborations, customers, dataScope);
        order.verify(collaborations).selectByPrimaryKey("collaboration");
        order.verify(customers).selectByPrimaryKey("customer");
        order.verify(dataScope).hasDataPermission("sales", "org", "other-sales",
                PermissionConstants.CUSTOMER_MANAGEMENT_UPDATE);
        order.verify(collaborations).deleteByPrimaryKey("collaboration");
    }

    @Test
    void batchChecksEveryRecordBeforeDeletingAnything() {
        CustomerCollaboration collaboration = new CustomerCollaboration();
        collaboration.setCustomerId("customer");
        when(collaborations.selectByPrimaryKey("valid")).thenReturn(collaboration);
        when(customers.selectByPrimaryKey("customer")).thenReturn(customer("customer", "sales"));
        when(dataScope.hasDataPermission("sales", "org", "sales",
                PermissionConstants.CUSTOMER_MANAGEMENT_UPDATE)).thenReturn(true);
        assertEquals(CrmHttpResultCode.FORBIDDEN, assertThrows(GenericException.class,
                () -> mutations().batchDelete(List.of("valid", "missing"))).getErrorCode());
        CustomerCollaboration denied = new CustomerCollaboration();
        denied.setCustomerId("other-customer");
        when(collaborations.selectByPrimaryKey("denied")).thenReturn(denied);
        when(customers.selectByPrimaryKey("other-customer")).thenReturn(customer("other-customer", "other-sales"));
        assertEquals(CrmHttpResultCode.DATA_PERMISSION_FORBIDDEN_ERROR, assertThrows(GenericException.class,
                () -> mutations().batchDelete(List.of("valid", "denied"))).getErrorCode());
        verify(collaborations, never()).deleteByIds(anyList());
    }

    @Test
    void deniedCustomerRoleDataScopeStopsCollaborationChanges() {
        CustomerCollaboration collaboration = new CustomerCollaboration();
        collaboration.setId("collaboration");
        collaboration.setCustomerId("other-customer");
        when(collaborations.selectByPrimaryKey("collaboration")).thenReturn(collaboration);
        when(customers.selectByPrimaryKey("other-customer")).thenReturn(customer("other-customer", "other-sales"));
        CustomerCollaborationUpdateRequest request = new CustomerCollaborationUpdateRequest();
        request.setId("collaboration");
        CustomerCollaborationService mutations = mutations();
        assertEquals(CrmHttpResultCode.DATA_PERMISSION_FORBIDDEN_ERROR,
                assertThrows(GenericException.class, () -> mutations.delete("collaboration")).getErrorCode());
        assertEquals(CrmHttpResultCode.DATA_PERMISSION_FORBIDDEN_ERROR,
                assertThrows(GenericException.class, () -> mutations.update(request, "sales")).getErrorCode());
        verify(collaborations, never()).deleteByPrimaryKey(any());
        verify(collaborationWrites, never()).updatePermission(any(), any(), any(), any(), anyLong());
    }

    private CustomerCollaborationService mutations() {
        CustomerCollaborationService mutations = new CustomerCollaborationService();
        ReflectionTestUtils.setField(mutations, "associationPermissionService", service);
        ReflectionTestUtils.setField(mutations, "customerCollaborationMapper", collaborations);
        ReflectionTestUtils.setField(mutations, "extCustomerCollaborationMapper", collaborationWrites);
        return mutations;
    }

    @Test
    void relationCanBeMaintainedFromEitherAuthorizedEndButNotAcrossOrganizations() {
        CustomerRelation relation = new CustomerRelation();
        relation.setSourceCustomerId("source");
        relation.setTargetCustomerId("target");
        when(relations.selectByPrimaryKey("relation")).thenReturn(relation);
        Customer source = customer("source", "other-sales");
        Customer target = customer("target", "sales");
        when(customers.selectByPrimaryKey("source")).thenReturn(source);
        when(customers.selectByPrimaryKey("target")).thenReturn(target);
        when(dataScope.hasDataPermission("sales", "org", "sales",
                PermissionConstants.CUSTOMER_MANAGEMENT_UPDATE)).thenReturn(true);
        assertDoesNotThrow(() -> service.checkRelation("relation"));
        target.setOwner("other-sales");
        assertThrows(GenericException.class, () -> service.checkRelation("relation"));
        source.setOwner("sales");
        assertDoesNotThrow(() -> service.checkRelation("relation"));
        target.setOrganizationId("other-org");
        assertThrows(GenericException.class, () -> service.checkRelation("relation"));
        assertThrows(GenericException.class, () -> service.checkRelation("missing"));
    }

    @Test
    void customerProviderDoesNotExposeCrossOrganizationResources() {
        CustomerResourceAccessContextProvider provider = new CustomerResourceAccessContextProvider();
        ReflectionTestUtils.setField(provider, "customerMapper", customers);
        Customer customer = customer("customer", "sales");
        when(customers.selectByPrimaryKey("customer")).thenReturn(customer);
        when(customers.selectByIds(List.of("customer"))).thenReturn(List.of(customer));
        assertNotNull(provider.getAccessContext("customer", "org"));
        assertEquals("sales", provider.batchGetOwnerIds(List.of("customer"), "org").get("customer"));
        assertNull(provider.getAccessContext("customer", "other-org"));
        assertTrue(provider.batchGetOwnerIds(List.of("customer"), "other-org").isEmpty());
    }

    private Customer customer(String id, String owner) {
        Customer customer = new Customer();
        customer.setId(id);
        customer.setOwner(owner);
        customer.setOrganizationId("org");
        return customer;
    }
}
