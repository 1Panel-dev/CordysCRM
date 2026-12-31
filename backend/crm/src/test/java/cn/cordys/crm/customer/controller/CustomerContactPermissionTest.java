package cn.cordys.crm.customer.controller;

import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.common.constants.BusinessModuleField;
import cn.cordys.common.constants.FormKeyConstants;
import cn.cordys.common.constants.InternalUser;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.dto.UserDeptDTO;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.permission.CsPermissionAspect;
import cn.cordys.common.permission.ParentResourcePermissionService;
import cn.cordys.common.permission.PermissionCache;
import cn.cordys.common.permission.RelatedResourcePermissionService;
import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.service.BaseService;
import cn.cordys.common.service.DataScopeService;
import cn.cordys.common.service.UserQueryService;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.approval.constants.ApprovalStatus;
import cn.cordys.crm.approval.constants.ApprovalTaskType;
import cn.cordys.crm.approval.domain.ApprovalInstance;
import cn.cordys.crm.approval.domain.ApprovalTask;
import cn.cordys.crm.approval.dto.StatusPermissionDTO;
import cn.cordys.crm.approval.dto.response.StatusPermissionSettingResponse;
import cn.cordys.crm.approval.service.ApprovalFlowService;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.customer.domain.CustomerCollaboration;
import cn.cordys.crm.customer.domain.CustomerContact;
import cn.cordys.crm.customer.dto.request.CustomerContactAddRequest;
import cn.cordys.crm.customer.dto.request.CustomerContactDisableRequest;
import cn.cordys.crm.customer.dto.request.CustomerContactUpdateRequest;
import cn.cordys.crm.customer.dto.response.CustomerContactGetResponse;
import cn.cordys.crm.customer.dto.response.CustomerContactListResponse;
import cn.cordys.crm.customer.mapper.ExtCustomerContactMapper;
import cn.cordys.crm.customer.service.CustomerCollaborationService;
import cn.cordys.crm.customer.service.CustomerContactFieldService;
import cn.cordys.crm.customer.service.CustomerContactResourceAccessContextProvider;
import cn.cordys.crm.customer.service.CustomerContactService;
import cn.cordys.crm.customer.service.CustomerResourceAccessContextProvider;
import cn.cordys.crm.opportunity.domain.Opportunity;
import cn.cordys.crm.opportunity.service.OpportunityResourceAccessContextProvider;
import cn.cordys.crm.system.dto.field.DatasourceField;
import cn.cordys.crm.system.dto.request.ResourceBatchEditRequest;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.mapper.ExtStatisticMapper;
import cn.cordys.crm.system.notice.CommonNoticeSendService;
import cn.cordys.crm.system.service.LogService;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.crm.system.service.ModuleFormService;
import cn.cordys.crm.system.service.StatisticFieldService;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.security.SessionConstants;
import cn.cordys.security.SessionUser;
import org.apache.shiro.session.Session;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.util.ThreadContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 真实权限切面与服务共同校验客户联系人，协作读授权不能扩大原有联系人集合或绕过组织与审批限制。
 */
class CustomerContactPermissionTest {
    private static final String READ = PermissionConstants.CUSTOMER_MANAGEMENT_READ;
    private static final String CONTACT_READ = PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_READ;
    private static final String UPDATE = PermissionConstants.CUSTOMER_MANAGEMENT_UPDATE;
    private static final String CONTACT_UPDATE = PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_UPDATE;
    private static final String DELETE = PermissionConstants.CUSTOMER_MANAGEMENT_DELETE;
    private static final String CONTACT_DELETE = PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_DELETE;
    private static final String USER = "reader";
    private static final String ORG = "org-example";
    private static final String CUSTOMER = "customer-example";

    @SuppressWarnings("unchecked")
    private final BaseMapper<Customer> customers = mock(BaseMapper.class);
    @SuppressWarnings("unchecked")
    private final BaseMapper<CustomerContact> contactRecords = mock(BaseMapper.class);
    @SuppressWarnings("unchecked")
    private final BaseMapper<CustomerCollaboration> collaborationMapper = mock(BaseMapper.class);
    private final CustomerResourceAccessContextProvider provider = new CustomerResourceAccessContextProvider();
    private final ExtCustomerContactMapper contacts = mock(ExtCustomerContactMapper.class);
    private final CustomerCollaborationService collaborations = mock(CustomerCollaborationService.class);
    private final BaseService base = mock(BaseService.class);
    private final UserQueryService users = mock(UserQueryService.class);
    private final DataScopeService dataScope = spy(new DataScopeService());
    private final ApprovalFlowService approvals = mock(ApprovalFlowService.class);
    private final ResourcePermissionService resourcePermissions = new ResourcePermissionService();
    private final RelatedResourcePermissionService relatedPermissions = mock(RelatedResourcePermissionService.class);
    private final ExtStatisticMapper relatedFields = mock(ExtStatisticMapper.class);
    private final PermissionCache permissions = mock(PermissionCache.class);
    private final CustomerContactService service = spy(new CustomerContactService());
    private final CustomerContactFieldService contactFields = mock(CustomerContactFieldService.class);
    private final StatisticFieldService statistics = mock(StatisticFieldService.class);
    private final CommonNoticeSendService notices = mock(CommonNoticeSendService.class);
    private final ModuleFormCacheService formCache = mock(ModuleFormCacheService.class);
    private final ModuleFormService forms = mock(ModuleFormService.class);
    private final DeptDataPermissionDTO scope = new DeptDataPermissionDTO();
    private final SessionUser user = new SessionUser();
    private final Customer customer = new Customer();
    private final UserDeptDTO ownerDepartment = new UserDeptDTO("owner", "dept-a", "示例部门");
    private CustomerContactController controller;
    private ApplicationContext previousContext;
    private Subject previousSubject;

    @BeforeEach
    void preparePermissionChain() {
        previousContext = (ApplicationContext) ReflectionTestUtils.getField(CommonBeanFactory.class, "context");
        previousSubject = ThreadContext.getSubject();
        ApplicationContext context = mock(ApplicationContext.class);
        when(context.getBean(PermissionCache.class)).thenReturn(permissions);
        when(permissions.getPermissionIds(anyString(), anyString()))
                .thenReturn(Set.of(READ, PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_READ));
        new CommonBeanFactory().setApplicationContext(context);
        user.setId(USER);
        user.setOrganizationIds(Set.of(ORG));
        Subject subject = mock(Subject.class);
        Session session = mock(Session.class);
        when(subject.getSession()).thenReturn(session);
        when(session.getAttribute(SessionConstants.ATTR_USER)).thenReturn(user);
        ThreadContext.bind(subject);
        OrganizationContext.setOrganizationId(ORG);

        customer.setId(CUSTOMER);
        customer.setOrganizationId(ORG);
        customer.setOwner("owner");
        when(customers.selectByPrimaryKey(CUSTOMER)).thenReturn(customer);
        when(customers.selectByIds(List.of(CUSTOMER))).thenReturn(List.of(customer));
        when(contacts.listByCustomerId(CUSTOMER)).thenReturn(List.of(
                contact("mine", USER), contact("owner", "owner"),
                contact("collaboration", "collaborator"), contact("read-only", "reader-only")));
        scope.setSelf(true);
        doReturn(scope).when(dataScope).getDeptDataPermission(anyString(), anyString(), anyString());
        ReflectionTestUtils.setField(dataScope, "userQueryService", users);
        Map<String, UserDeptDTO> departments = Map.of(
                "owner", ownerDepartment,
                USER, new UserDeptDTO(USER, "dept-a", "示例部门"),
                "collaborator", new UserDeptDTO("collaborator", "dept-b", "其他部门"));
        when(base.getUserDeptMapByUserId("owner", ORG)).thenReturn(departments.get("owner"));
        when(base.getUserDeptMapByUserIds(anyList(), eq(ORG))).thenReturn(departments);
        when(base.getUserDeptMapByUserIds(anySet(), eq(ORG))).thenReturn(departments);
        when(users.getUserDeptMapByUserIds(anyList(), eq(ORG))).thenReturn(departments);
        configureCollaboration("NONE");
        when(relatedFields.selectBusinessFieldValue(eq("customer"), anyString(), eq(CUSTOMER)))
                .thenAnswer(invocation -> switch ((String) invocation.getArgument(1)) {
                case "owner" -> customer.getOwner();
                case "organization_id" -> customer.getOrganizationId();
                case "in_shared_pool" -> String.valueOf(customer.getInSharedPool());
                default -> null;
                });
        ReflectionTestUtils.setField(relatedPermissions, "extStatisticMapper", relatedFields);
        ReflectionTestUtils.setField(relatedPermissions, "customerCollaborationService", collaborations);
        when(relatedPermissions.getCustomerTabDataPermission(anyString(), anyString(), anyString()))
                .thenCallRealMethod();
        ReflectionTestUtils.setField(relatedPermissions, "userQueryService", users);
        when(relatedPermissions.mergeCustomerTabDataPermission(any(), any(), any())).thenCallRealMethod();

        ReflectionTestUtils.setField(provider, "customerMapper", customers);
        ReflectionTestUtils.setField(provider, "collaborationMapper", collaborationMapper);
        ReflectionTestUtils.setField(resourcePermissions, "dataScopeService", dataScope);
        ReflectionTestUtils.setField(resourcePermissions, "relatedResourcePermissionService", relatedPermissions);
        ReflectionTestUtils.setField(resourcePermissions, "approvalFlowService", approvals);
        CustomerContactResourceAccessContextProvider contactProvider = new CustomerContactResourceAccessContextProvider();
        ReflectionTestUtils.setField(contactProvider, "contactMapper", contactRecords);
        ReflectionTestUtils.setField(resourcePermissions, "contextProviders", List.of(provider, contactProvider));
        ReflectionTestUtils.invokeMethod(resourcePermissions, "initializeProviders");
        ReflectionTestUtils.setField(service, "customerMapper", customers);
        ReflectionTestUtils.setField(service, "customerContactMapper", contactRecords);
        ReflectionTestUtils.setField(service, "dataScopeService", dataScope);
        ReflectionTestUtils.setField(service, "resourcePermissionService", resourcePermissions);
        ReflectionTestUtils.setField(service, "relatedResourcePermissionService", relatedPermissions);
        ReflectionTestUtils.setField(service, "customerContactFieldService", contactFields);
        ReflectionTestUtils.setField(service, "statisticFieldService", statistics);
        ReflectionTestUtils.setField(service, "commonNoticeSendService", notices);
        ReflectionTestUtils.setField(service, "moduleFormCacheService", formCache);
        ReflectionTestUtils.setField(service, "moduleFormService", forms);
        ReflectionTestUtils.setField(service, "extCustomerContactMapper", contacts);
        ReflectionTestUtils.setField(service, "baseService", base);
        // 仅跳过字段展示组装，联系人过滤与权限判断全部执行真实代码。
        doAnswer(invocation -> invocation.getArgument(0)).when(service).buildListData(anyList(), eq(ORG));
        doReturn(Map.of()).when(service).getListOptionMap(eq(ORG), anyList());
        CustomerContactController target = new CustomerContactController();
        ParentResourcePermissionService parents = new ParentResourcePermissionService();
        ReflectionTestUtils.setField(parents, "fields", relatedFields);
        ReflectionTestUtils.setField(parents, "permissions", resourcePermissions);
        ReflectionTestUtils.setField(parents, "customerMapper", customers);
        ReflectionTestUtils.setField(parents, "collaborations", collaborations);
        ReflectionTestUtils.setField(target, "parentPermissions", parents);
        ReflectionTestUtils.setField(target, "customerContactService", service);
        ReflectionTestUtils.setField(target, "dataScopeService", dataScope);
        CsPermissionAspect aspect = new CsPermissionAspect();
        ReflectionTestUtils.setField(aspect, "resourcePermissionService", resourcePermissions);
        AspectJProxyFactory factory = new AspectJProxyFactory(target);
        factory.addAspect(aspect);
        controller = factory.getProxy();
    }

    @ParameterizedTest
    @ValueSource(strings = { UPDATE, CONTACT_UPDATE })
    void 编辑和启停联系人须有对应的数据范围(String permission) {
        when(permissions.getPermissionIds(USER, ORG)).thenReturn(Set.of(permission));
        CustomerContact record = detail("contact", "owner");
        CustomerContactUpdateRequest request = new CustomerContactUpdateRequest();
        request.setId(record.getId());
        request.setName("更新名称");
        CustomerContactDisableRequest disableRequest = new CustomerContactDisableRequest();
        if (UPDATE.equals(permission)) {
            assertForbidden(() -> service.update(request, USER, ORG));
            assertForbidden(() -> service.enable(record.getId(), USER, ORG));
            assertForbidden(() -> service.disable(record.getId(), disableRequest, USER, ORG));
        } else {
            assertForbidden(() -> controller.update(request));
            assertForbidden(() -> controller.enable(record.getId()));
            assertForbidden(() -> controller.disable(record.getId(), disableRequest));
        }

        verify(contactRecords, never()).update(any());
        verify(contactRecords, never()).updateById(any());
        verifyNoInteractions(contactFields, statistics, notices);
    }

    @ParameterizedTest
    @ValueSource(strings = { UPDATE, CONTACT_UPDATE })
    void 有对应数据范围时可以编辑和启停联系人(String permission) {
        when(permissions.getPermissionIds(USER, ORG)).thenReturn(Set.of(permission));
        CustomerContact record = detail("contact", CONTACT_UPDATE.equals(permission) ? USER : "owner");
        record.setEnable(true);
        if (UPDATE.equals(permission)) {
            customer.setOwner(USER);
        }
        CustomerContactUpdateRequest request = new CustomerContactUpdateRequest();
        request.setId(record.getId());
        request.setName("更新名称");
        request.setOwner("collaborator");
        CustomerContactDisableRequest disableRequest = new CustomerContactDisableRequest();
        OperationLogContext.putEmptySpan();
        try {
            if (UPDATE.equals(permission)) {
                // 联系人入口要求联系人权限，服务层仍可使用已有的客户授权。
                assertForbidden(() -> controller.update(request));
                assertForbidden(() -> controller.disable(record.getId(), disableRequest));
                assertForbidden(() -> controller.enable(record.getId()));
                service.update(request, USER, ORG);
                service.disable(record.getId(), disableRequest, USER, ORG);
                record.setEnable(false);
                service.enable(record.getId(), USER, ORG);
            } else {
                controller.update(request);
                controller.disable(record.getId(), disableRequest);
                record.setEnable(false);
                controller.enable(record.getId());
            }
        } finally {
            OperationLogContext.clear();
        }

        verify(contactRecords).update(argThat(change -> request.getName().equals(change.getName())
                && request.getOwner().equals(change.getOwner())));
        verify(contactRecords).updateById(argThat(change -> Boolean.FALSE.equals(change.getEnable())));
        verify(contactRecords).updateById(argThat(change -> Boolean.TRUE.equals(change.getEnable())));
    }

    @Test
    void 创建和换绑联系人时必须能选择目标客户() {
        when(permissions.getPermissionIds(USER, ORG)).thenReturn(Set.of(
                READ, PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_ADD, CONTACT_UPDATE));
        var add = new CustomerContactAddRequest();
        add.setCustomerId(CUSTOMER);
        assertForbidden(() -> controller.add(add));

        CustomerContact record = detail("contact", USER);
        record.setCustomerId(null);
        var update = new CustomerContactUpdateRequest();
        update.setId(record.getId());
        update.setCustomerId(CUSTOMER);
        assertForbidden(() -> controller.update(update));
        verify(contactRecords, never()).insert(any());
        verify(contactRecords, never()).update(any());
        verifyNoInteractions(contactFields, statistics, notices);
    }

    @Test
    void 编辑联系人仍校验修改前后客户的组织归属() {
        when(permissions.getPermissionIds(USER, ORG)).thenReturn(Set.of(CONTACT_UPDATE));
        CustomerContact record = detail("contact", USER);
        CustomerContactUpdateRequest request = new CustomerContactUpdateRequest();
        request.setId(record.getId());
        customer.setOrganizationId("other-org");
        assertForbidden(() -> controller.update(request));

        customer.setOrganizationId(ORG);
        Customer target = new Customer();
        target.setId("other-customer");
        target.setOrganizationId("other-org");
        when(customers.selectByPrimaryKey(target.getId())).thenReturn(target);
        request.setCustomerId(target.getId());
        assertForbidden(() -> controller.update(request));

        verify(contactRecords, never()).update(any());
        verifyNoInteractions(contactFields, statistics, notices);
    }

    @Test
    void 批量编辑包含其他组织联系人时整批拒绝() {
        CustomerContact local = detail("local-contact", USER);
        CustomerContact foreign = detail("other-contact", USER);
        foreign.setOrganizationId("other-org");
        ResourceBatchEditRequest request = new ResourceBatchEditRequest();
        request.setIds(List.of(local.getId(), foreign.getId()));
        when(contactRecords.selectByIds(request.getIds())).thenReturn(List.of(local, foreign));

        assertForbidden(() -> service.batchUpdate(request, USER, ORG));

        verifyNoInteractions(contactFields, statistics, notices);
    }

    @Test
    void 批量修改所属客户仍校验目标客户组织归属() {
        CustomerContact record = detail("contact", USER);
        Customer target = new Customer();
        target.setId("other-customer");
        target.setOrganizationId("other-org");
        when(customers.selectByPrimaryKey(target.getId())).thenReturn(target);
        DatasourceField field = new DatasourceField();
        field.setBusinessKey(BusinessModuleField.CUSTOMER_CONTACT_CUSTOMER.getBusinessKey());
        ResourceBatchEditRequest request = new ResourceBatchEditRequest();
        request.setIds(List.of(record.getId()));
        request.setFieldId("customer-field");
        request.setFieldValue(target.getId());
        when(contactRecords.selectByIds(request.getIds())).thenReturn(List.of(record));
        when(contactFields.getAndCheckField(request.getFieldId(), ORG)).thenReturn(field);

        assertForbidden(() -> service.batchUpdate(request, USER, ORG));

        verifyNoInteractions(statistics, notices);
    }

    @ParameterizedTest
    @ValueSource(strings = { DELETE, CONTACT_DELETE })
    void 只读协作人有删除权限和数据范围时可以删除联系人(String permission) {
        when(permissions.getPermissionIds(USER, ORG)).thenReturn(Set.of(permission));
        scope.setAll(true);
        configureCollaboration("READ_ONLY");
        CustomerContact record = detail("owner", "owner");

        OperationLogContext.putEmptySpan();
        try {
            if (DELETE.equals(permission)) {
                assertForbidden(() -> controller.delete(record.getId()));
                service.delete(record.getId(), USER, ORG);
            } else {
                controller.delete(record.getId());
            }
        } finally {
            OperationLogContext.clear();
        }

        verify(contactRecords).deleteByPrimaryKey(record.getId());
        verify(contactFields).deleteByResourceId(record.getId());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void 部门数据范围允许删除受协作隔离的联系人(boolean batch) {
        when(permissions.getPermissionIds(USER, ORG)).thenReturn(Set.of(CONTACT_DELETE));
        scope.setSelf(false);
        scope.setDeptIds(Set.of("dept-a"));
        CustomerContact record = detail("department-contact", "owner");
        doThrow(new GenericException(CrmHttpResultCode.FORBIDDEN)).when(relatedPermissions)
                .checkIsolatedData(FormKeyConstants.CONTACT, record.getId(), USER, ORG);

        if (batch) {
            configureBatchDelete(List.of(record));
            controller.batchDelete(List.of(record.getId()));
            verify(contactRecords).deleteByIds(List.of(record.getId()));
        } else {
            OperationLogContext.putEmptySpan();
            try {
                controller.delete(record.getId());
            } finally {
                OperationLogContext.clear();
            }
            verify(contactRecords).deleteByPrimaryKey(record.getId());
        }
    }

    @Test
    void 批量删除包含超出角色范围的联系人时整批拒绝() {
        when(permissions.getPermissionIds(USER, ORG)).thenReturn(Set.of(CONTACT_DELETE));
        scope.setSelf(false);
        scope.setDeptIds(Set.of("dept-a"));
        CustomerContact allowed = detail("allowed", "owner");
        CustomerContact outside = detail("outside", "collaborator");
        configureBatchDelete(List.of(allowed, outside));

        assertThrows(GenericException.class, () -> controller.batchDelete(List.of(allowed.getId(), outside.getId())));

        verify(contactRecords, never()).deleteByIds(anyList());
        verifyNoInteractions(contactFields, statistics, notices);
    }

    @Test
    void 仅凭客户协作授权仍不能删除隔离联系人() {
        when(permissions.getPermissionIds(USER, ORG)).thenReturn(Set.of(DELETE));
        configureCollaboration("JOINT_FOLLOW");
        CustomerContact record = detail("isolated", "owner");
        doThrow(new GenericException(CrmHttpResultCode.FORBIDDEN)).when(relatedPermissions)
                .checkIsolatedData(FormKeyConstants.CONTACT, record.getId(), USER, ORG);

        assertForbidden(() -> controller.delete(record.getId()));

        verify(contactRecords, never()).deleteByPrimaryKey(record.getId());
        verifyNoInteractions(contactFields, statistics, notices);
    }

    @ParameterizedTest
    @ValueSource(strings = { DELETE, CONTACT_DELETE })
    void 只读协作人删除联系人仍校验组织和数据范围(String permission) {
        when(permissions.getPermissionIds(USER, ORG)).thenReturn(Set.of(permission));
        configureCollaboration("READ_ONLY");
        CustomerContact record = detail("owner", "owner");
        assertForbidden(() -> controller.delete(record.getId()));

        scope.setAll(true);
        record.setOrganizationId("foreign-org");
        assertForbidden(() -> controller.delete(record.getId()));

        verify(contactRecords, never()).deleteByPrimaryKey(anyString());
        verifyNoInteractions(contactFields, statistics, notices);
    }

    @Test
    void 管理员可以删除同组织未关联客户的联系人() {
        user.setId(InternalUser.ADMIN.getValue());
        CustomerContact record = detail("standalone", "owner");
        record.setCustomerId(null);

        OperationLogContext.putEmptySpan();
        try {
            controller.delete(record.getId());
        } finally {
            OperationLogContext.clear();
        }

        verify(contactRecords).deleteByPrimaryKey(record.getId());
        verify(contactFields).deleteByResourceId(record.getId());
    }

    @ParameterizedTest
    @ValueSource(strings = { DELETE, CONTACT_DELETE })
    void 未关联客户的联系人仍要求联系人删除权限和数据范围(String permission) {
        when(permissions.getPermissionIds(USER, ORG)).thenReturn(Set.of(permission));
        scope.setAll(DELETE.equals(permission));
        CustomerContact record = detail("standalone", "owner");
        record.setCustomerId(null);

        assertForbidden(() -> controller.delete(record.getId()));

        verify(contactRecords, never()).deleteByPrimaryKey(anyString());
        verifyNoInteractions(contactFields, statistics, notices);
    }

    @Test
    void 批量删除支持未关联客户及只读协作客户下有权删除的联系人() {
        when(permissions.getPermissionIds(USER, ORG)).thenReturn(Set.of(CONTACT_DELETE));
        configureCollaboration("READ_ONLY");
        CustomerContact standalone = detail("standalone", USER);
        standalone.setCustomerId(null);
        CustomerContact linked = detail("linked", USER);
        List<String> ids = List.of(standalone.getId(), linked.getId());
        configureBatchDelete(List.of(standalone, linked));

        var result = controller.batchDelete(ids);

        assertEquals(2, result.getSuccess());
        assertEquals(0, result.getFail());
        verify(contactRecords).deleteByIds(ids);
        verify(contactFields).deleteByResourceIds(ids);
    }

    @ParameterizedTest
    @ValueSource(strings = { "CONTACT", "CUSTOMER", "BOTH" })
    void 删除联系人仅使用联系人的角色数据范围(String access) {
        when(permissions.getPermissionIds(USER, ORG)).thenReturn(switch (access) {
        case "CONTACT" -> Set.of(CONTACT_DELETE);
        case "CUSTOMER" -> Set.of(DELETE);
        default -> Set.of(CONTACT_DELETE, DELETE);
        });
        CustomerContact record = detail("example", "CONTACT".equals(access) ? USER : "owner");
        if (!"CONTACT".equals(access)) {
            customer.setOwner(USER);
        }

        if (!"CONTACT".equals(access)) {
            assertForbidden(() -> controller.delete(record.getId()));
            verify(contactRecords, never()).deleteByPrimaryKey(anyString());
            return;
        }

        OperationLogContext.putEmptySpan();
        try {
            controller.delete(record.getId());
        } finally {
            OperationLogContext.clear();
        }

        verify(contactRecords).deleteByPrimaryKey(record.getId());
        verify(contactFields).deleteByResourceId(record.getId());
    }

    @ParameterizedTest
    @ValueSource(strings = { "CUSTOMER_ONLY", "OUTSIDE_SCOPE", "FOREIGN_ORG" })
    void 更新及启停拒绝缺少联系人更新权限或越界的记录(String access) {
        when(permissions.getPermissionIds(USER, ORG)).thenReturn(Set.of(
                "CUSTOMER_ONLY".equals(access) ? PermissionConstants.CUSTOMER_MANAGEMENT_UPDATE
                        : PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_UPDATE));
        CustomerContact record = detail("target", "OUTSIDE_SCOPE".equals(access) ? "owner" : USER);
        if ("FOREIGN_ORG".equals(access)) {
            record.setOrganizationId("foreign-org");
            scope.setAll(true);
        }
        CustomerContactUpdateRequest request = new CustomerContactUpdateRequest();
        request.setId(record.getId());

        assertForbidden(() -> controller.update(request));
        assertForbidden(() -> controller.enable(record.getId()));
        assertForbidden(() -> controller.disable(record.getId(), new CustomerContactDisableRequest()));

        verify(contactRecords, never()).update(any(CustomerContact.class));
        verify(contactRecords, never()).updateById(any(CustomerContact.class));
        verifyNoInteractions(contactFields, statistics, notices);
    }

    @Test
    void 批量删除包含其他组织的联系人时整批拒绝() {
        when(permissions.getPermissionIds(USER, ORG)).thenReturn(Set.of(CONTACT_DELETE));
        scope.setAll(true);
        CustomerContact local = detail("local", USER);
        CustomerContact foreign = detail("foreign", USER);
        foreign.setOrganizationId("foreign-org");
        configureBatchDelete(List.of(local, foreign));

        assertForbidden(() -> controller.batchDelete(List.of(local.getId(), foreign.getId())));

        verify(contactRecords, never()).deleteByIds(anyList());
        verifyNoInteractions(contactFields, statistics, notices);
    }

    private void configureBatchDelete(List<CustomerContact> records) {
        List<String> ids = records.stream().map(CustomerContact::getId).toList();
        when(contactRecords.selectByIds(ids)).thenReturn(records);
        ReflectionTestUtils.setField(service, "opportunityMapper", mock(BaseMapper.class));
        ReflectionTestUtils.setField(service, "logService", mock(LogService.class));
    }

    @AfterEach
    void clearPermissionContext() {
        OrganizationContext.clear();
        ThreadContext.unbindSubject();
        if (previousSubject != null) {
            ThreadContext.bind(previousSubject);
        }
        new CommonBeanFactory().setApplicationContext(previousContext);
    }

    @ParameterizedTest
    @ValueSource(strings = { "SELF", "DEPARTMENT", "ALL" })
    void 仅联系人查看权限可读取本人部门或全部范围的详情(String access) {
        when(permissions.getPermissionIds(USER, ORG)).thenReturn(Set.of(CONTACT_READ));
        CustomerContact record = detail("owner", "owner");
        switch (access) {
        case "SELF" -> record.setOwner(USER);
        case "DEPARTMENT" -> {
            scope.setSelf(false);
            scope.setDeptIds(Set.of("dept-a"));
        }
        default -> scope.setAll(true);
        }
        prepareDetailDisplay();
        assertEquals(record.getId(), controller.get(record.getId()).getId());
        verifyNoInteractions(collaborationMapper);
    }

    @ParameterizedTest
    @ValueSource(strings = { "SELF", "DEPARTMENT" })
    void 仅联系人查看权限不能读取范围外负责人的详情(String access) {
        when(permissions.getPermissionIds(USER, ORG)).thenReturn(Set.of(CONTACT_READ));
        CustomerContact record = detail("collaboration", "collaborator");
        if ("DEPARTMENT".equals(access)) {
            scope.setSelf(false);
            scope.setDeptIds(Set.of("dept-a"));
        }
        assertDetailForbidden(record.getId());
    }

    @ParameterizedTest
    @ValueSource(strings = { "SELF", "ALL", "ADMIN" })
    void 本人全部范围及管理员均不能读取其他组织联系人详情(String access) {
        CustomerContact record = detail("mine", USER);
        record.setOrganizationId("foreign-org");
        scope.setAll("ALL".equals(access));
        if ("ADMIN".equals(access)) {
            user.setId(InternalUser.ADMIN.getValue());
            record.setOwner(user.getId());
        }
        assertDetailForbidden(record.getId());
        verifyNoInteractions(customers, contacts);
    }

    @Test
    void 无可用组织时拒绝联系人详情() {
        CustomerContact record = detail("mine", USER);
        OrganizationContext.clear();
        user.setOrganizationIds(Set.of());
        assertDetailForbidden(record.getId());
        verifyNoInteractions(customers, contacts);
    }

    @ParameterizedTest
    @CsvSource({ "OWNER,owner,owner", "COLLABORATION,mine,reader", "READ_ONLY,read-only,reader-only",
            "JOINT_FOLLOW,owner,owner" })
    void 仅客户查看权限保留本人客户和协作客户的联系人详情(String access, String id, String owner) {
        when(permissions.getPermissionIds(USER, ORG)).thenReturn(Set.of(READ));
        if ("OWNER".equals(access)) {
            customer.setOwner(USER);
        } else {
            configureCollaboration(access);
        }
        CustomerContact record = detail(id, owner);
        prepareDetailDisplay();
        assertEquals(record.getId(), controller.get(record.getId()).getId());
        verify(contacts).listByCustomerId(CUSTOMER);
    }

    @Test
    void 仅客户查看权限不能凭本人联系人越过所属客户权限() {
        when(permissions.getPermissionIds(USER, ORG)).thenReturn(Set.of(READ));
        CustomerContact record = detail("mine", USER);
        assertDetailForbidden(record.getId());
        verifyNoInteractions(contacts);
    }

    @Test
    void 客户负责人不能读取联系人列表已过滤的其他协作人详情() {
        when(permissions.getPermissionIds(USER, ORG)).thenReturn(Set.of(READ));
        customer.setOwner(USER);
        CustomerContact record = detail("collaboration", "collaborator");
        assertDetailForbidden(record.getId());
        verifyNoInteractions(contacts);
    }

    @Test
    void 双查看权限在联系人范围不足时仍可通过客户联系人范围读取() {
        customer.setOwner(USER);
        CustomerContact record = detail("owner", "owner");
        prepareDetailDisplay();
        assertEquals(record.getId(), controller.get(record.getId()).getId());
        verify(dataScope).hasDataPermission(USER, ORG, record.getOwner(), CONTACT_READ);
        verify(contacts).listByCustomerId(CUSTOMER);
    }

    @Test
    void 无查看角色权限不能读取本人联系人详情() {
        when(permissions.getPermissionIds(USER, ORG)).thenReturn(Set.of());
        customer.setOwner(USER);
        CustomerContact record = detail("mine", USER);
        assertDetailForbidden(record.getId());
        verifyNoInteractions(contacts);
    }

    @Test
    void 不存在的联系人详情保持空结果() {
        assertNull(controller.get("missing"));
        verifyNoInteractions(customers, contacts, contactFields, formCache, forms);
    }

    @ParameterizedTest
    @CsvSource({ "COLLABORATION,mine", "READ_ONLY,mine|owner|read-only", "JOINT_FOLLOW,mine|owner|read-only" })
    void 协作客户通过权限切面且保留原联系人过滤(String type, String expected) {
        configureCollaboration(type);
        assertContacts(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = { "OWNER", "ALL", "DEPARTMENT", "DEPARTMENT_COLLABORATOR", "ADMIN" })
    void 客户联系人合并角色和协作读取范围(String access) {
        String expected = "mine|owner|read-only";
        switch (access) {
        case "OWNER" -> customer.setOwner(USER);
        case "ALL" -> {
            scope.setAll(true);
            expected = "mine|owner|collaboration|read-only";
        }
        case "ADMIN" -> {
            user.setId(InternalUser.ADMIN.getValue());
            scope.setAll(true);
            expected = "mine|owner|collaboration|read-only";
        }
        default -> {
            scope.setSelf(false);
            scope.setDeptIds(Set.of("dept-a"));
            expected = "mine|owner";
            if ("DEPARTMENT_COLLABORATOR".equals(access)) {
                configureCollaboration("COLLABORATION");
                ownerDepartment.setDeptId("dept-b");
                expected = "mine";
            }
        }
        }
        assertContacts(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = { "READ_ONLY", "JOINT_FOLLOW" })
    void 角色查看范围允许时可打开协作范围之外的联系人详情(String access) {
        configureCollaboration(access);
        when(dataScope.hasDataPermission(USER, ORG, "collaborator", CONTACT_READ)).thenReturn(true);
        CustomerContact record = detail("collaboration", "collaborator");
        prepareDetailDisplay();
        assertEquals(record.getId(), controller.get(record.getId()).getId());
    }

    @Test
    void 无客户协作关系的联系人详情仍使用联系人角色范围() {
        when(dataScope.hasDataPermission(USER, ORG, "collaborator", CONTACT_READ)).thenReturn(true);
        CustomerContact record = detail("collaboration", "collaborator");
        prepareDetailDisplay();
        assertEquals(record.getId(), controller.get(record.getId()).getId());
    }

    @ParameterizedTest
    @ValueSource(strings = { "SELF", "ALL", "DEPARTMENT" })
    void 仅客户信息成员获得角色可见的联系人以及自己负责的联系人(String roleScope) {
        configureCollaboration("COLLABORATION");
        scope.setSelf("SELF".equals(roleScope));
        scope.setAll("ALL".equals(roleScope));
        scope.setDeptIds("DEPARTMENT".equals(roleScope) ? Set.of("dept-a") : Set.of());
        assertContacts(switch (roleScope) {
        case "ALL" -> "mine|owner|collaboration|read-only";
        case "DEPARTMENT" -> "mine|owner";
        default -> "mine";
        });
        CustomerContact record = detail("owner", "owner");
        record.setCreateUser(USER);
        if ("SELF".equals(roleScope)) {
            assertDetailForbidden(record.getId());
        } else {
            prepareDetailDisplay();
            assertEquals(record.getId(), controller.get(record.getId()).getId());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "READ_ONLY", "JOINT_FOLLOW" })
    void 全量协作读取保留当前客户负责人的联系人(String previousType) {
        configureCollaboration(previousType);
        customer.setOwner("collaborator");
        assertContacts("mine|owner|collaboration|read-only");
    }

    @Test
    void 有协作与联系人查看权限仍须客户查看角色权限() {
        configureCollaboration("COLLABORATION");
        when(permissions.getPermissionIds(USER, ORG))
                .thenReturn(Set.of(PermissionConstants.CUSTOMER_MANAGEMENT_CONTACT_READ));
        assertForbidden(() -> controller.list(CUSTOMER));
        verifyNoInteractions(collaborationMapper);
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void 无协作且客户不在数据范围时拒绝(boolean self) {
        scope.setSelf(self);
        assertForbidden(() -> controller.list(CUSTOMER));
    }

    @ParameterizedTest
    @CsvSource({ "ALL,FOREIGN", "ALL,MISSING", "ADMIN,FOREIGN", "ADMIN,MISSING",
            "ALL,NULL_ORG", "ADMIN,NULL_ORG", "ALL,BLANK_ORG", "ADMIN,BLANK_ORG" })
    void 全部范围与管理员也不能读取跨组织不存在或无组织客户(String access, String invalid) {
        scope.setAll("ALL".equals(access));
        if ("ADMIN".equals(access)) {
            user.setId(InternalUser.ADMIN.getValue());
        }
        configureCollaboration("COLLABORATION");
        switch (invalid) {
        case "FOREIGN" -> customer.setOrganizationId("foreign-org");
        case "MISSING" -> when(customers.selectByPrimaryKey(CUSTOMER)).thenReturn(null);
        case "NULL_ORG" -> {
            assertForbidden(() -> service.listByCustomerId(CUSTOMER, user.getId(), null, scope));
            return;
        }
        case "BLANK_ORG" -> {
            assertForbidden(() -> service.listByCustomerId(CUSTOMER, user.getId(), " ", scope));
            return;
        }
        }
        assertForbidden(() -> controller.list(CUSTOMER));
    }

    @ParameterizedTest
    @ValueSource(strings = { "NONE", "COLLABORATION", "READ_ONLY" })
    void 普通及协作用户均保留审批状态禁止查看的校验(String type) {
        configureCollaboration(type);
        if ("NONE".equals(type)) {
            customer.setOwner(USER);
        }
        denyApprovalStatusRead();
        assertForbidden(() -> controller.list(CUSTOMER));
        verify(approvals).getStatusPermissionsByFormType(FormKeyConstants.CUSTOMER, ORG);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = " ")
    void 客户移入公海后旧协作关系不能代替公海权限(String owner) {
        configureCollaboration("COLLABORATION");
        customer.setOwner(owner);
        assertForbidden(() -> controller.list(CUSTOMER));
        verifyNoInteractions(collaborationMapper);
    }

    @ParameterizedTest
    @CsvSource({ "false,CUSTOMER_MANAGEMENT:UPDATE", "false,CUSTOMER_MANAGEMENT:DELETE",
            "false,CUSTOMER_MANAGEMENT:EXPORT", "false,CUSTOMER_MANAGEMENT:TRANSFER",
            "false,CUSTOMER_MANAGEMENT:RECYCLE", "true,CUSTOMER_MANAGEMENT:UPDATE",
            "true,CUSTOMER_MANAGEMENT:DELETE", "true,CUSTOMER_MANAGEMENT:EXPORT",
            "true,CUSTOMER_MANAGEMENT:TRANSFER", "true,CUSTOMER_MANAGEMENT:RECYCLE" })
    void 协作读取不能扩大客户写操作或批量权限(boolean batch, String permission) {
        configureCollaboration("COLLABORATION");
        when(permissions.getPermissionIds(USER, ORG)).thenReturn(Set.of(permission));
        assertForbidden(() -> {
            if (batch) {
                resourcePermissions.checkBatchResourcePermission(permission, List.of(CUSTOMER),
                        FormKeyConstants.CUSTOMER, USER, ORG);
            } else {
                resourcePermissions.checkResourcePermission(permission, CUSTOMER, FormKeyConstants.CUSTOMER, USER, ORG);
            }
        });
        if (PermissionConstants.CUSTOMER_MANAGEMENT_EXPORT.equals(permission)) {
            verifyNoInteractions(collaborationMapper);
        } else {
            verify(collaborationMapper).select(any(CustomerCollaboration.class));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "COLLABORATION", "READ_ONLY", "JOINT_FOLLOW" })
    void 批量查看客户复用当前用户的协作读取授权(String type) {
        configureCollaboration(type);
        when(permissions.getPermissionIds(USER, ORG)).thenReturn(Set.of(READ));

        assertDoesNotThrow(() -> resourcePermissions.checkBatchResourcePermission(READ, List.of(CUSTOMER),
                FormKeyConstants.CUSTOMER, USER, ORG));

        verify(collaborationMapper).countByExample(any(CustomerCollaboration.class));
    }

    @ParameterizedTest
    @ValueSource(strings = { READ, PermissionConstants.OPPORTUNITY_MANAGEMENT_READ })
    @SuppressWarnings("unchecked")
    void 客户协作不能扩大其他表单的数据范围(String permission) {
        configureCollaboration("COLLABORATION");
        when(permissions.getPermissionIds(USER, ORG)).thenReturn(Set.of(permission));
        BaseMapper<Opportunity> opportunities = mock(BaseMapper.class);
        Opportunity opportunity = new Opportunity();
        opportunity.setId("opportunity-example");
        opportunity.setOrganizationId(ORG);
        opportunity.setOwner("other-owner");
        when(opportunities.selectByPrimaryKey(opportunity.getId())).thenReturn(opportunity);
        OpportunityResourceAccessContextProvider opportunityProvider = new OpportunityResourceAccessContextProvider();
        ReflectionTestUtils.setField(opportunityProvider, "opportunityMapper", opportunities);
        ReflectionTestUtils.setField(resourcePermissions, "contextProviders", List.of(provider, opportunityProvider));
        ReflectionTestUtils.invokeMethod(resourcePermissions, "initializeProviders");
        assertForbidden(() -> resourcePermissions.checkResourcePermission(permission, opportunity.getId(),
                FormKeyConstants.OPPORTUNITY, USER, ORG));
        verifyNoInteractions(collaborationMapper);
    }

    @Test
    @SuppressWarnings("unchecked")
    void 有效审批待办保留跳过状态限制的读取授权() {
        configureCollaboration("COLLABORATION");
        denyApprovalStatusRead();
        BaseMapper<ApprovalTask> tasks = mock(BaseMapper.class);
        BaseMapper<ApprovalInstance> instances = mock(BaseMapper.class);
        ApprovalTask task = new ApprovalTask();
        task.setApproverId(USER);
        task.setInstanceId("instance-example");
        task.setNodeId("node-example");
        task.setStatus(ApprovalStatus.APPROVING.name());
        task.setType(ApprovalTaskType.NL.name());
        ApprovalInstance instance = new ApprovalInstance();
        instance.setResourceId(CUSTOMER);
        instance.setApprovalStatus(ApprovalStatus.APPROVING.name());
        instance.setCurrentNodeId(task.getNodeId());
        when(tasks.selectByPrimaryKey("task-example")).thenReturn(task);
        when(instances.selectByPrimaryKey("instance-example")).thenReturn(instance);
        ReflectionTestUtils.setField(resourcePermissions, "approvalTaskMapper", tasks);
        ReflectionTestUtils.setField(resourcePermissions, "approvalInstanceMapper", instances);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Approval-Task-Id", "task-example");
        RequestAttributes previous = RequestContextHolder.getRequestAttributes();
        try {
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
            assertContacts("mine");
            verify(tasks).selectByPrimaryKey("task-example");
            verifyNoInteractions(approvals);
        } finally {
            RequestContextHolder.setRequestAttributes(previous);
        }
    }

    private void denyApprovalStatusRead() {
        customer.setApprovalStatus("APPROVING");
        StatusPermissionDTO status = new StatusPermissionDTO();
        status.setApprovalStatus("APPROVING");
        status.setPermission(READ);
        status.setEnabled(false);
        StatusPermissionSettingResponse setting = new StatusPermissionSettingResponse();
        setting.setStatusPermissions(List.of(status));
        when(approvals.getStatusPermissionsByFormType(FormKeyConstants.CUSTOMER, ORG)).thenReturn(setting);
    }

    private void configureCollaboration(String type) {
        CustomerCollaboration other = collaboration("collaborator", "COLLABORATION");
        CustomerCollaboration readOnly = collaboration("reader-only", "READ_ONLY");
        doAnswer(invocation -> {
            CustomerCollaboration query = invocation.getArgument(0);
            assertEquals(CUSTOMER, query.getCustomerId(), "协作授权必须绑定当前客户");
            assertEquals(USER, query.getUserId(), "协作授权必须绑定当前用户");
            return "NONE".equals(type) ? 0L : 1L;
        }).when(collaborationMapper).countByExample(any(CustomerCollaboration.class));
        doAnswer(invocation -> {
            CustomerCollaboration query = invocation.getArgument(0);
            assertEquals(CUSTOMER, query.getCustomerId(), "协作授权必须绑定当前客户");
            assertEquals(USER, query.getUserId(), "协作授权必须绑定当前用户");
            return "NONE".equals(type) ? List.of() : List.of(collaboration(USER, type));
        }).when(collaborationMapper).select(any(CustomerCollaboration.class));
        when(collaborations.selectByCustomerId(CUSTOMER)).thenReturn("NONE".equals(type)
                ? List.of(other, readOnly)
                : List.of(other, readOnly, collaboration(USER, type)));
        when(collaborations.selectByCustomerIdAndUserId(CUSTOMER, USER)).thenReturn("NONE".equals(type)
                ? List.of()
                : List.of(collaboration(USER, type)));
        when(relatedPermissions.getIsolatedOwnerIds(CUSTOMER, USER, ORG)).thenReturn(Set.of("collaborator"));
    }

    private CustomerContact detail(String id, String owner) {
        CustomerContact record = new CustomerContact();
        record.setId(id);
        record.setCustomerId(CUSTOMER);
        record.setOwner(owner);
        record.setOrganizationId(ORG);
        when(contactRecords.selectByPrimaryKey(id)).thenReturn(record);
        return record;
    }

    private void prepareDetailDisplay() {
        when(base.setCreateUpdateOwnerUserName(any(CustomerContactGetResponse.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(contactFields.setBusinessRefFieldValue(anyList(), anyList(), anyMap()))
                .thenAnswer(invocation -> invocation.getArgument(2));
        when(formCache.getBusinessFormConfig(anyString(), anyString())).thenReturn(new ModuleFormConfigDTO());
        when(forms.getOptionMap(any(ModuleFormConfigDTO.class), anyList())).thenAnswer(invocation -> new HashMap<>());
    }

    private void assertDetailForbidden(String id) {
        prepareDetailDisplay();
        GenericException error = assertThrows(GenericException.class, () -> controller.get(id));
        var code = error.getErrorCode();
        assertTrue(code == CrmHttpResultCode.FORBIDDEN || code == CrmHttpResultCode.DATA_PERMISSION_FORBIDDEN_ERROR,
                () -> "Unexpected permission error code: " + code);
        verifyNoInteractions(contactFields, formCache, forms);
    }

    private void assertContacts(String expected) {
        assertEquals(List.of(expected.split("\\|")), controller.list(CUSTOMER).getList().stream()
                .map(CustomerContactListResponse::getId).toList());
    }

    private void assertForbidden(Executable action) {
        GenericException error = assertThrows(GenericException.class, action);
        var code = error.getErrorCode();
        assertTrue(code == CrmHttpResultCode.FORBIDDEN || code == CrmHttpResultCode.DATA_PERMISSION_FORBIDDEN_ERROR,
                () -> "Unexpected permission error code: " + code);
        verifyNoInteractions(contacts);
    }

    private CustomerCollaboration collaboration(String userId, String type) {
        CustomerCollaboration result = new CustomerCollaboration();
        result.setUserId(userId);
        result.setCustomerId(CUSTOMER);
        result.setCollaborationType(type);
        return result;
    }

    private CustomerContactListResponse contact(String id, String owner) {
        CustomerContactListResponse result = new CustomerContactListResponse();
        result.setId(id);
        result.setOwner(owner);
        result.setCustomerId(CUSTOMER);
        return result;
    }

    @ParameterizedTest
    @CsvSource({ "owner,true,true,true", "collaborator,true,true,false", "owner,false,true,false",
            "collaborator,false,false,true" })
    void 商机联系人按联系人角色范围或商机关联可见(String owner, boolean contactRead, boolean isolated, boolean visible) {
        CustomerContactListResponse contact = contact("linked", owner);
        when(contacts.getById(contact.getId(), ORG)).thenReturn(List.of(contact));
        when(permissions.getPermissionIds(USER, ORG)).thenReturn(contactRead ? Set.of(CONTACT_READ) : Set.of());
        scope.setSelf(false);
        scope.setDeptIds(Set.of("dept-a"));
        when(relatedPermissions.isIsolatedData(FormKeyConstants.CONTACT, contact.getId(), USER, ORG))
                .thenReturn(isolated);

        assertEquals(visible ? List.of(contact) : List.of(), service.getOpportunityContactList(contact.getId(), ORG)
                .getList());
    }
}
