package cn.cordys.common.permission;

import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.FormKeyConstants;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.dto.ExportSelectRequest;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.service.DataScopeService;
import cn.cordys.common.util.Translator;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.approval.constants.ApprovalStatus;
import cn.cordys.crm.approval.constants.ApprovalTaskType;
import cn.cordys.crm.approval.domain.ApprovalInstance;
import cn.cordys.crm.approval.domain.ApprovalTask;
import cn.cordys.crm.approval.dto.StatusPermissionDTO;
import cn.cordys.crm.approval.dto.response.StatusPermissionSettingResponse;
import cn.cordys.crm.approval.mapper.ExtApprovalCommentMapper;
import cn.cordys.crm.approval.mapper.ExtApprovalInstanceMapper;
import cn.cordys.crm.approval.service.ApprovalFlowService;
import cn.cordys.crm.customer.controller.CustomerContactController;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.customer.domain.CustomerCollaboration;
import cn.cordys.crm.customer.domain.CustomerContact;
import cn.cordys.crm.customer.service.CustomerContactResourceAccessContextProvider;
import cn.cordys.crm.customer.service.CustomerResourceAccessContextProvider;
import cn.cordys.crm.customer.service.CustomerService;
import cn.cordys.crm.follow.controller.FollowUpPlanController;
import cn.cordys.crm.follow.controller.FollowUpRecordController;
import cn.cordys.crm.follow.domain.FollowUpPlan;
import cn.cordys.crm.follow.domain.FollowUpRecord;
import cn.cordys.crm.follow.dto.request.FollowUpPlanUpdateRequest;
import cn.cordys.crm.follow.dto.request.FollowUpRecordUpdateRequest;
import cn.cordys.crm.follow.service.FollowUpPlanResourceAccessContextProvider;
import cn.cordys.crm.follow.service.FollowUpRecordResourceAccessContextProvider;
import cn.cordys.crm.form.domain.CustomForm;
import cn.cordys.crm.form.service.CustomFormService;
import cn.cordys.crm.lead.domain.Lead;
import cn.cordys.crm.lead.dto.request.LeadTransitionCustomerRequest;
import cn.cordys.crm.lead.mapper.ExtLeadMapper;
import cn.cordys.crm.lead.service.LeadResourceAccessContextProvider;
import cn.cordys.crm.lead.service.LeadService;
import cn.cordys.crm.opportunity.domain.Opportunity;
import cn.cordys.crm.opportunity.domain.OpportunityQuotation;
import cn.cordys.crm.opportunity.service.OpportunityQuotationResourceAccessContextProvider;
import cn.cordys.crm.opportunity.service.OpportunityResourceAccessContextProvider;
import cn.cordys.crm.order.controller.OrderController;
import cn.cordys.crm.order.domain.Order;
import cn.cordys.crm.order.service.OrderResourceAccessContextProvider;
import cn.cordys.crm.order.service.OrderService;
import cn.cordys.crm.product.controller.ProductController;
import cn.cordys.crm.product.domain.Product;
import cn.cordys.crm.product.service.ProductResourceAccessContextProvider;
import cn.cordys.crm.system.controller.ChangeLogController;
import cn.cordys.crm.system.dto.response.ChangeLogResponse;
import cn.cordys.crm.system.notice.CommonNoticeSendService;
import cn.cordys.crm.system.service.ChangeLogService;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import cn.cordys.security.SessionUtils;
import jakarta.servlet.ServletException;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockMakers;
import org.mockito.MockedStatic;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContext;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyList;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ResourcePermissionServiceTest {
    private final ResourcePermissionService service = new ResourcePermissionService();
    private final RelatedResourcePermissionService relatedPermissions = mock(RelatedResourcePermissionService.class);
    private final DataScopeService dataScope = spy(new DataScopeService());
    private final OpportunityResourceAccessContextProvider opportunities =
            new OpportunityResourceAccessContextProvider();
    private final OpportunityQuotationResourceAccessContextProvider quotations =
            new OpportunityQuotationResourceAccessContextProvider();
    @SuppressWarnings("unchecked")
    private final BaseMapper<Opportunity> opportunityMapper = mock(BaseMapper.class);
    @SuppressWarnings("unchecked")
    private final BaseMapper<OpportunityQuotation> quotationMapper = mock(BaseMapper.class);
    private final Opportunity opportunity = new Opportunity();
    private final OpportunityQuotation quotation = new OpportunityQuotation();
    private final LeadResourceAccessContextProvider leads = new LeadResourceAccessContextProvider();
    @SuppressWarnings("unchecked")
    private final BaseMapper<Lead> leadMapper = mock(BaseMapper.class);
    @SuppressWarnings("unchecked")
    private final BaseMapper<CustomerContact> contactMapper = mock(BaseMapper.class);
    private final Lead lead = new Lead();
    private final LeadService conversion = new LeadService();
    private final CustomerService customers = mock(CustomerService.class);
    private final CommonNoticeSendService notices = mock(CommonNoticeSendService.class);
    private final LeadTransitionCustomerRequest conversionRequest = new LeadTransitionCustomerRequest();
    private final ExtLeadMapper extLeadMapper = mock(ExtLeadMapper.class);
    private final ExtApprovalCommentMapper commentMentions = mock(ExtApprovalCommentMapper.class);
    private MessageSource previousMessageSource;
    private LocaleContext previousLocaleContext;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "dataScopeService", dataScope);
        ReflectionTestUtils.setField(service, "relatedResourcePermissionService", relatedPermissions);
        ReflectionTestUtils.setField(service, "extApprovalCommentMapper", commentMentions);
        ReflectionTestUtils.setField(opportunities, "opportunityMapper", opportunityMapper);
        ReflectionTestUtils.setField(quotations, "quotationMapper", quotationMapper);
        ReflectionTestUtils.setField(leads, "leadMapper", leadMapper);
        register(List.of(opportunities, quotations, leads));
        opportunity.setId("opportunity-id");
        opportunity.setOrganizationId("org");
        opportunity.setOwner("sales");
        quotation.setId("quotation-id");
        quotation.setOpportunityId(opportunity.getId());
        quotation.setOrganizationId("org");
        quotation.setCreateUser("sales");
        when(opportunityMapper.selectByPrimaryKey(opportunity.getId())).thenReturn(opportunity);
        when(quotationMapper.selectByPrimaryKey(quotation.getId())).thenReturn(quotation);
        when(opportunityMapper.selectByIds(List.of(opportunity.getId()))).thenReturn(List.of(opportunity));
        when(quotationMapper.selectByIds(List.of(quotation.getId()))).thenReturn(List.of(quotation));
        DeptDataPermissionDTO self = new DeptDataPermissionDTO();
        self.setSelf(true);
        doReturn(self).when(dataScope).getDeptDataPermission("sales", "org", "permission");
        doReturn(self).when(dataScope).getDeptDataPermission("sales", "org",
                PermissionConstants.LEAD_MANAGEMENT_UPDATE);
        lead.setId("clue-id");
        lead.setOrganizationId("org");
        lead.setOwner("sales");
        lead.setName("示例线索");
        lead.setPhone("00000000000");
        lead.setApprovalStatus("NONE");
        when(leadMapper.selectByPrimaryKey(lead.getId())).thenReturn(lead);
        when(leadMapper.selectByIds(List.of(lead.getId()))).thenReturn(List.of(lead));
        ReflectionTestUtils.setField(conversion, "leadMapper", leadMapper);
        ReflectionTestUtils.setField(conversion, "extLeadMapper", extLeadMapper);
        ReflectionTestUtils.setField(conversion, "resourcePermissionService", service);
        ReflectionTestUtils.setField(conversion, "customerService", customers);
        ReflectionTestUtils.setField(conversion, "customerContactMapper", contactMapper);
        ReflectionTestUtils.setField(conversion, "commonNoticeSendService", notices);
        previousMessageSource = (MessageSource) ReflectionTestUtils.getField(Translator.class, "messageSource");
        conversionRequest.setClueId(lead.getId());
        conversionRequest.setName("示例客户");
        Customer customer = new Customer();
        customer.setId("customer-id");
        customer.setOwner("sales");
        when(customers.add(conversionRequest, "sales", "org")).thenReturn(customer);
        when(contactMapper.selectListByLambda(any())).thenReturn(List.of(new CustomerContact()));
        // 条件更新命中未转化线索时返回 1, 返回 0 表示已被并发请求抢先转化
        when(extLeadMapper.updateTransitionIfAbsent(eq(lead.getId()), eq("org"), eq(FormKey.CUSTOMER.name()),
                eq(customer.getId()), eq("sales"), anyLong())).thenReturn(1);

        previousMessageSource = (MessageSource) ReflectionTestUtils.getField(Translator.class, "messageSource");
        previousLocaleContext = LocaleContextHolder.getLocaleContext();
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/cordys-crm");
        messages.setDefaultEncoding("UTF-8");
        new Translator().setMessageSource(messages);
        LocaleContextHolder.setLocale(Locale.SIMPLIFIED_CHINESE);
    }

    @AfterEach
    void restoreMessages() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        new Translator().setMessageSource(previousMessageSource);
        LocaleContextHolder.setLocaleContext(previousLocaleContext);
        RequestContextHolder.resetRequestAttributes();
    }

    private void register(List<ResourceAccessContextProvider> providers) {
        ReflectionTestUtils.setField(service, "contextProviders", providers);
        service.initializeProviders();
    }

    private MockedStatic<PermissionUtils> mockPermissions() {
        // 全局 subclass 引擎不支持静态方法，仅权限测试显式使用 inline 引擎。
        return mockStatic(PermissionUtils.class, withSettings().mockMaker(MockMakers.INLINE));
    }

    private void withRolePermission(Runnable action) {
        try (MockedStatic<PermissionUtils> roles = mockPermissions()) {
            roles.when(() -> PermissionUtils.hasPermission("permission")).thenReturn(true);
            roles.when(() -> PermissionUtils.hasPermission(PermissionConstants.PRODUCT_MANAGEMENT_EXPORT))
                    .thenReturn(true);
            action.run();
        }
    }

    private void single(String form) {
        service.checkResourcePermission("permission", form + "-id", form, "sales", "org");
    }

    private void batch(String form) {
        service.checkBatchResourcePermission("permission", List.of(form + "-id"), form, "sales", "org");
    }

    @ParameterizedTest
    @ValueSource(strings = { "opportunity", "quotation" })
    void selfScopeChecksSingleResourcesAndBatches(String form) {
        withRolePermission(() -> {
            assertDoesNotThrow(() -> single(form));
            assertDoesNotThrow(() -> batch(form));
            opportunity.setOwner("other-sales");
            quotation.setCreateUser("other-sales");
            assertThrows(GenericException.class, () -> single(form));
            assertThrows(GenericException.class, () -> batch(form));
        });
    }

    @ParameterizedTest
    @ValueSource(strings = { "opportunity", "quotation" })
    void singleResourcesAndBatchesRequireOrganizationAndOwner(String form) {
        withRolePermission(() -> {
            opportunity.setOrganizationId("other-org");
            quotation.setOrganizationId("other-org");
            assertThrows(GenericException.class, () -> single(form));
            assertThrows(GenericException.class, () -> batch(form));
            opportunity.setOrganizationId("org");
            quotation.setOrganizationId("org");
            opportunity.setOwner(null);
            quotation.setCreateUser(null);
            assertThrows(GenericException.class, () -> single(form));
            assertThrows(GenericException.class, () -> batch(form));
        });
    }

    @Test
    void quotationSelfScopeUsesCreatorInsteadOfOpportunityOwner() {
        withRolePermission(() -> {
            opportunity.setOwner("other-sales");
            assertDoesNotThrow(() -> single("quotation"));
            opportunity.setOwner("sales");
            quotation.setCreateUser("other-sales");
            assertThrows(GenericException.class, () -> single("quotation"));
            verifyNoInteractions(opportunityMapper);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {PermissionConstants.OPPORTUNITY_QUOTATION_UPDATE,
            PermissionConstants.OPPORTUNITY_QUOTATION_VOIDED})
    void quotationBatchChecksEveryCreatorBeforeWriting(String permission) {
        OpportunityQuotation second = new OpportunityQuotation();
        second.setId("second");
        second.setOrganizationId("org");
        second.setCreateUser("other-sales");
        List<String> ids = List.of(quotation.getId(), second.getId());
        when(quotationMapper.selectByIds(ids)).thenReturn(List.of(quotation, second));
        DeptDataPermissionDTO scope = new DeptDataPermissionDTO();
        scope.setSelf(true);
        doReturn(scope).when(dataScope).getDeptDataPermission("sales", "org", permission);
        Runnable check = () -> service.checkBatchResourcePermission(permission, ids, FormKeyConstants.QUOTATION,
                "sales", "org");
        try (var roles = mockPermissions()) {
            roles.when(() -> PermissionUtils.hasPermission(permission)).thenReturn(true);
            assertThrows(GenericException.class, check::run);
            second.setCreateUser("sales");
            assertDoesNotThrow(check::run);
            second.setCreateUser("other-sales");
            scope.setAll(true);
            assertDoesNotThrow(check::run);
            second.setOrganizationId("another-org");
            assertThrows(GenericException.class, check::run);
            when(quotationMapper.selectByIds(ids)).thenReturn(List.of(quotation));
            assertThrows(GenericException.class, check::run);
        }
    }

    @Test
    void quotationBatchApprovalStillChecksOrganizationWithoutRequiringCreatorScope() {
        String permission = PermissionConstants.OPPORTUNITY_QUOTATION_APPROVAL;
        Runnable check = () -> service.checkBatchResourcePermission(permission, List.of(quotation.getId()),
                FormKeyConstants.QUOTATION, "sales", "org");
        try (var roles = mockPermissions()) {
            roles.when(() -> PermissionUtils.hasPermission(permission)).thenReturn(true);
            quotation.setCreateUser("other-sales");
            assertDoesNotThrow(check::run);
            verifyNoInteractions(dataScope);
            quotation.setOrganizationId("another-org");
            assertThrows(GenericException.class, check::run);
        }
    }

    @Test
    void missingProviderContextAndIncompleteOwnerMapAreDenied() {
        ResourceAccessContextProvider provider = mock(ResourceAccessContextProvider.class);
        when(provider.getFormType()).thenReturn("test");
        register(List.of(provider));
        withRolePermission(() -> {
            assertThrows(GenericException.class, () -> single("unknown"));
            assertThrows(GenericException.class, () -> batch("unknown"));
            assertThrows(GenericException.class, () -> single("test"));
            assertThrows(GenericException.class, () -> batch("test"));
            when(provider.batchGetOwnerIds(List.of("one", "missing"), "org"))
                    .thenReturn(Map.of("one", "sales"));
            assertThrows(GenericException.class, () -> service.checkBatchResourcePermission(
                    "permission", List.of("one", "missing"), "test", "sales", "org"));
        });
    }

    @Test
    void duplicateAndBlankRegistrationFailInitialization() {
        assertThrows(IllegalStateException.class, () -> register(List.of(opportunities, opportunities)));
        ResourceAccessContextProvider invalid = mock(ResourceAccessContextProvider.class);
        when(invalid.getFormType()).thenReturn(" ");
        assertThrows(IllegalStateException.class, () -> register(List.of(invalid)));
    }

    @Test
    void allProductionProvidersHaveUniqueFormTypes() throws Exception {
        var scanner = new org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(
                new org.springframework.core.type.filter.AssignableTypeFilter(ResourceAccessContextProvider.class));
        List<ResourceAccessContextProvider> providers = new ArrayList<>();
        for (var definition : scanner.findCandidateComponents("cn.cordys.crm")) {
            providers.add((ResourceAccessContextProvider) Class.forName(definition.getBeanClassName())
                    .getDeclaredConstructor().newInstance());
        }
        assertFalse(providers.isEmpty());
        assertDoesNotThrow(() -> register(providers));
        assertEquals("quotation", quotations.getFormType());
        assertEquals("opportunity", opportunities.getFormType());
        assertTrue(providers.stream().anyMatch(provider -> "contact".equals(provider.getFormType())));
    }

    @Test
    void quotationOrganizationAndApprovalStatusArePreserved() {
        quotation.setApprovalStatus("NONE");
        assertEquals("NONE", quotations.getAccessContext(quotation.getId(), "org").getApprovalStatus());
        quotation.setOrganizationId("other-org");
        withRolePermission(() -> {
            assertThrows(GenericException.class, () -> single("quotation"));
            assertThrows(GenericException.class, () -> batch("quotation"));
        });
    }

    @Test
    void springLifecycleRejectsDuplicateProviders() {
        ReflectionTestUtils.setField(service, "contextProviders", List.of(opportunities, opportunities));
        var processor = new org.springframework.beans.factory.annotation.InitDestroyAnnotationBeanPostProcessor();
        processor.setInitAnnotationType(jakarta.annotation.PostConstruct.class);
        assertThrows(org.springframework.beans.factory.BeanCreationException.class,
                () -> processor.postProcessBeforeInitialization(service, "resourcePermissionService"));
    }

    @Test
    void allScopeCanAccessAnotherOwnersResources() {
        DeptDataPermissionDTO all = new DeptDataPermissionDTO();
        all.setAll(true);
        doReturn(all).when(dataScope).getDeptDataPermission("sales", "org", "permission");
        opportunity.setOwner("other-sales");
        quotation.setCreateUser("other-sales");
        withRolePermission(() -> {
            assertDoesNotThrow(() -> single("opportunity"));
            assertDoesNotThrow(() -> single("quotation"));
            assertDoesNotThrow(() -> batch("opportunity"));
            assertDoesNotThrow(() -> batch("quotation"));
        });
    }

    @Test
    void orderDownloadChecksDataScopeBeforeLoggingEvenWhenCollaborationAllowsReading() throws Exception {
        OrderResourceAccessContextProvider provider = new OrderResourceAccessContextProvider();
        @SuppressWarnings("unchecked")
        BaseMapper<Order> orderMapper = mock(BaseMapper.class);
        ReflectionTestUtils.setField(provider, "orderMapper", orderMapper);
        Order order = new Order();
        order.setOrganizationId("org");
        order.setOwner("other-sales");
        when(orderMapper.selectByPrimaryKey("order-id")).thenReturn(order);
        register(List.of(provider));
        DeptDataPermissionDTO self = new DeptDataPermissionDTO();
        self.setSelf(true);
        doReturn(self).when(dataScope).getDeptDataPermission(eq("sales"), eq("org"), anyString());
        when(relatedPermissions.hasRelatedReadPermission(FormKeyConstants.ORDER, "order-id", "sales", "org"))
                .thenReturn(true);

        OrderService orders = mock(OrderService.class);
        OrderController controller = new OrderController();
        ReflectionTestUtils.setField(controller, "orderService", orders);
        CsPermissionAspect aspect = new CsPermissionAspect();
        ReflectionTestUtils.setField(aspect, "resourcePermissionService", service);
        AspectJProxyFactory factory = new AspectJProxyFactory(controller);
        factory.addAspect(aspect);
        OrderController endpoint = factory.getProxy();
        var mvc = MockMvcBuilders.standaloneSetup(endpoint).build();
        String url = "/order/download/order-id";
        try (var roles = mockPermissions();
                var session = mockStatic(SessionUtils.class, withSettings().mockMaker(MockMakers.INLINE));
                var org = mockStatic(OrganizationContext.class, withSettings().mockMaker(MockMakers.INLINE))) {
            session.when(SessionUtils::getUserId).thenReturn("sales");
            org.when(OrganizationContext::getOrganizationId).thenReturn("org");
            roles.when(() -> PermissionUtils.hasPermission(PermissionConstants.ORDER_READ)).thenReturn(true);
            roles.when(() -> PermissionUtils.hasPermission(PermissionConstants.ORDER_DOWNLOAD)).thenReturn(true);
            assertDoesNotThrow(() -> endpoint.getSnapshot("order-id"));
            for (String checkOnly : List.of("true", "false")) {
                ServletException denied = assertThrows(ServletException.class,
                        () -> mvc.perform(get(url).param("checkOnly", checkOnly)));
                assertEquals(CrmHttpResultCode.DATA_PERMISSION_FORBIDDEN_ERROR,
                        ((GenericException) denied.getCause()).getErrorCode());
            }
            order.setOwner("sales");
            mvc.perform(get(url).param("checkOnly", "true")).andExpect(status().isOk());
            verify(orders, never()).download(anyString(), anyString(), anyString());
            mvc.perform(get(url)).andExpect(status().isOk());
            verify(orders).download("order-id", "sales", "org");
        }
    }

    @Test
    void roleReadScopeAllowsViewingRelatedDataOutsideCollaborationScope() {
        String permission = PermissionConstants.OPPORTUNITY_MANAGEMENT_READ;
        String form = FormKey.OPPORTUNITY.getKey();
        doReturn(true).when(dataScope).hasDataPermission("reader", "org", "sales", permission);
        when(relatedPermissions.isIsolatedData(form, opportunity.getId(), "reader", "org")).thenReturn(true);
        try (MockedStatic<PermissionUtils> roles = mockPermissions()) {
            roles.when(() -> PermissionUtils.hasPermission(permission)).thenReturn(true);
            assertDoesNotThrow(() -> service.checkResourcePermissionWithoutApprovalTask(
                    permission, opportunity.getId(), form, "reader", "org"));
            doReturn(false).when(dataScope).hasDataPermission("reader", "org", "sales", permission);
            assertThrows(GenericException.class, () -> service.checkResourcePermissionWithoutApprovalTask(
                    permission, opportunity.getId(), form, "reader", "org"));
        }
    }

    private static Stream<Arguments> followWriteOperations() {
        FollowUpPlanUpdateRequest plan = new FollowUpPlanUpdateRequest();
        plan.setId("plan-id");
        FollowUpRecordUpdateRequest record = new FollowUpRecordUpdateRequest();
        record.setId("record-id");
        return Stream.of(
                Arguments.of(FollowUpPlanController.class, "update", plan, PermissionConstants.FOLLOW_PLAN_UPDATE),
                Arguments.of(FollowUpPlanController.class, "delete", plan.getId(),
                        PermissionConstants.FOLLOW_PLAN_DELETE),
                Arguments.of(FollowUpRecordController.class, "update", record, PermissionConstants.FOLLOW_RECORD_UPDATE),
                Arguments.of(FollowUpRecordController.class, "delete", record.getId(),
                        PermissionConstants.FOLLOW_RECORD_DELETE));
    }

    @ParameterizedTest
    @MethodSource("followWriteOperations")
    @SuppressWarnings("unchecked")
    void followWritesUseTheRoleScopeOfTheStoredOwner(Class<?> controller, String operation, Object argument,
            String permission) throws NoSuchMethodException {
        FollowUpPlan plan = new FollowUpPlan();
        plan.setOwner("other-sales");
        plan.setOrganizationId("org");
        BaseMapper<FollowUpPlan> plans = mock(BaseMapper.class);
        when(plans.selectByPrimaryKey("plan-id")).thenReturn(plan);
        FollowUpPlanResourceAccessContextProvider planProvider = new FollowUpPlanResourceAccessContextProvider();
        ReflectionTestUtils.setField(planProvider, "followUpPlanMapper", plans);
        FollowUpRecord record = new FollowUpRecord();
        record.setOwner("other-sales");
        record.setOrganizationId("org");
        BaseMapper<FollowUpRecord> records = mock(BaseMapper.class);
        when(records.selectByPrimaryKey("record-id")).thenReturn(record);
        FollowUpRecordResourceAccessContextProvider recordProvider = new FollowUpRecordResourceAccessContextProvider();
        ReflectionTestUtils.setField(recordProvider, "followUpRecordMapper", records);
        register(List.of(planProvider, recordProvider));

        CsPermissionAspect aspect = new CsPermissionAspect();
        ReflectionTestUtils.setField(aspect, "resourcePermissionService", service);
        JoinPoint call = mock(JoinPoint.class);
        MethodSignature signature = mock(MethodSignature.class);
        when(call.getSignature()).thenReturn(signature);
        when(signature.getMethod()).thenReturn(controller.getMethod(operation, argument.getClass()));
        when(call.getArgs()).thenReturn(new Object[] { argument });

        DeptDataPermissionDTO scope = new DeptDataPermissionDTO();
        scope.setAll(true);
        doReturn(scope).when(dataScope).getDeptDataPermission("sales", "org", permission);
        try (var roles = mockPermissions();
                var session = mockStatic(SessionUtils.class, withSettings().mockMaker(MockMakers.INLINE));
                var org = mockStatic(OrganizationContext.class, withSettings().mockMaker(MockMakers.INLINE))) {
            session.when(SessionUtils::getUserId).thenReturn("sales");
            org.when(OrganizationContext::getOrganizationId).thenReturn("org");
            assertThrows(GenericException.class, () -> aspect.checkPermission(call));
            roles.when(() -> PermissionUtils.hasPermission(permission)).thenReturn(true);
            assertDoesNotThrow(() -> aspect.checkPermission(call));
            scope.setAll(false);
            scope.setSelf(true);
            assertThrows(GenericException.class, () -> aspect.checkPermission(call));
        }
    }

    @Test
    void rolePermissionIsStillRequired() {
        try (MockedStatic<PermissionUtils> ignored = mockPermissions()) {
            assertThrows(GenericException.class, () -> single("opportunity"));
            assertThrows(GenericException.class, () -> batch("quotation"));
        }
    }

    @Test
    void explicitRoleOnlyChecksRemainSupported() {
        withRolePermission(() -> {
            assertDoesNotThrow(() -> service.checkResourcePermission("permission", "id", "", "sales", "org"));
            assertDoesNotThrow(
                    () -> service.checkBatchResourcePermission("permission", List.of("id"), "", "sales", "org"));
        });
    }

    @ParameterizedTest
    @CsvSource({ "COLLABORATION,,false", "READ_ONLY,,false", "JOINT_FOLLOW,1,false",
            "READ_ONLY,1,false", "JOINT_FOLLOW,,true" })
    void customerCollaborationOnlyAddsThePermittedCustomerOperations(String type, Long expireTime,
            boolean canUpdate) {
        CustomerResourceAccessContextProvider provider = new CustomerResourceAccessContextProvider();
        @SuppressWarnings("unchecked")
        BaseMapper<Customer> customerMapper = mock(BaseMapper.class);
        @SuppressWarnings("unchecked")
        BaseMapper<CustomerCollaboration> collaborationMapper = mock(BaseMapper.class);
        ReflectionTestUtils.setField(provider, "customerMapper", customerMapper);
        ReflectionTestUtils.setField(provider, "collaborationMapper", collaborationMapper);
        register(List.of(provider));
        Customer customer = new Customer();
        customer.setId("customer-id");
        customer.setOrganizationId("org");
        customer.setOwner("other-sales");
        when(customerMapper.selectByPrimaryKey(customer.getId())).thenReturn(customer);
        CustomerCollaboration member = new CustomerCollaboration();
        member.setCollaborationType(type);
        member.setExpireTime(expireTime);
        when(collaborationMapper.countByExample(any(CustomerCollaboration.class))).thenReturn(1L);
        when(collaborationMapper.select(any(CustomerCollaboration.class))).thenReturn(List.of(member));
        try (MockedStatic<PermissionUtils> roles = mockPermissions()) {
            for (String permission : List.of(PermissionConstants.CUSTOMER_MANAGEMENT_READ,
                    PermissionConstants.CUSTOMER_MANAGEMENT_UPDATE, PermissionConstants.CUSTOMER_MANAGEMENT_TRANSFER,
                    PermissionConstants.CUSTOMER_MANAGEMENT_DELETE, PermissionConstants.CUSTOMER_MANAGEMENT_RECYCLE,
                    PermissionConstants.CUSTOMER_MANAGEMENT_MERGE)) {
                roles.when(() -> PermissionUtils.hasPermission(permission)).thenReturn(true);
                DeptDataPermissionDTO self = new DeptDataPermissionDTO();
                self.setSelf(true);
                doReturn(self).when(dataScope).getDeptDataPermission("sales", "org", permission);
                Runnable check = () -> service.checkResourcePermissionWithoutApprovalTask(permission, customer.getId(),
                        FormKeyConstants.CUSTOMER, "sales", "org");
                if (PermissionConstants.CUSTOMER_MANAGEMENT_READ.equals(permission)
                        || (canUpdate && List.of(PermissionConstants.CUSTOMER_MANAGEMENT_UPDATE,
                                PermissionConstants.CUSTOMER_MANAGEMENT_TRANSFER,
                                PermissionConstants.CUSTOMER_MANAGEMENT_DELETE,
                                PermissionConstants.CUSTOMER_MANAGEMENT_RECYCLE).contains(permission))) {
                    assertDoesNotThrow(check::run);
                } else {
                    assertThrows(GenericException.class, check::run);
                }
                DeptDataPermissionDTO all = new DeptDataPermissionDTO();
                all.setAll(true);
                doReturn(all).when(dataScope).getDeptDataPermission("sales", "org", permission);
                assertDoesNotThrow(check::run);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "customerContactExportSelect", "batchUpdate" })
    void contactBatchEndpointsUseContactOwnership(String methodName) {
        CustomerContactResourceAccessContextProvider contacts = new CustomerContactResourceAccessContextProvider();
        CustomerResourceAccessContextProvider customers = new CustomerResourceAccessContextProvider();
        @SuppressWarnings("unchecked")
        BaseMapper<CustomerContact> contactMapper = mock(BaseMapper.class);
        ReflectionTestUtils.setField(contacts, "contactMapper", contactMapper);
        register(List.of(customers, contacts));
        var method = java.util.Arrays.stream(CustomerContactController.class.getDeclaredMethods())
                .filter(candidate -> candidate.getName().equals(methodName)).findFirst().orElseThrow();
        var annotation = method.getAnnotation(CsBatchPermission.class);
        assertNotNull(annotation);
        assertEquals(FormKeyConstants.CONTACT, annotation.formType());
        CustomerContact contact = new CustomerContact();
        contact.setId("contact-id");
        contact.setOwner("sales");
        contact.setOrganizationId("org");
        when(contactMapper.selectByIds(List.of(contact.getId()))).thenReturn(List.of(contact));
        DeptDataPermissionDTO self = new DeptDataPermissionDTO();
        self.setSelf(true);
        doReturn(self).when(dataScope).getDeptDataPermission("sales", "org", annotation.value());
        Runnable check = () -> service.checkBatchResourcePermission(annotation.value(), List.of(contact.getId()),
                annotation.formType(), "sales", "org");
        try (MockedStatic<PermissionUtils> roles = mockPermissions()) {
            roles.when(() -> PermissionUtils.hasPermission(annotation.value())).thenReturn(true);
            assertDoesNotThrow(check::run);
            contact.setOwner("other-sales");
            assertThrows(GenericException.class, check::run);
            contact.setOwner("sales");
            contact.setOrganizationId("other-org");
            assertThrows(GenericException.class, check::run);
            when(contactMapper.selectByIds(List.of(contact.getId()))).thenReturn(List.of());
            assertThrows(GenericException.class, check::run);
        }
    }

    @Test
    void productExportChecksOrganizationWithoutRequiringAnOwner() throws Exception {
        ProductResourceAccessContextProvider products = new ProductResourceAccessContextProvider();
        @SuppressWarnings("unchecked")
        BaseMapper<Product> productMapper = mock(BaseMapper.class);
        ReflectionTestUtils.setField(products, "productMapper", productMapper);
        register(List.of(opportunities, quotations, products));
        Product product = new Product();
        product.setId("product-id");
        product.setOrganizationId("org");
        when(productMapper.selectByPrimaryKey(product.getId())).thenReturn(product);
        when(productMapper.selectByIds(List.of(product.getId()))).thenReturn(List.of(product));

        var annotation = ProductController.class.getDeclaredMethod("exportSelect", ExportSelectRequest.class)
                .getAnnotation(CsBatchPermission.class);
        assertNotNull(annotation);
        assertEquals(FormKeyConstants.PRODUCT, annotation.formType());
        assertEquals(PermissionConstants.PRODUCT_MANAGEMENT_EXPORT, annotation.value());
        Runnable single = () -> service.checkResourcePermission(annotation.value(), product.getId(),
                annotation.formType(), "sales", "org");
        Runnable batch = () -> service.checkBatchResourcePermission(annotation.value(), List.of(product.getId()),
                annotation.formType(), "sales", "org");
        withRolePermission(() -> {
            assertDoesNotThrow(single::run);
            assertDoesNotThrow(batch::run);
            product.setOrganizationId("other-org");
            assertThrows(GenericException.class, single::run);
            assertThrows(GenericException.class, batch::run);
            product.setOrganizationId("org");
            when(productMapper.selectByPrimaryKey(product.getId())).thenReturn(null);
            when(productMapper.selectByIds(List.of(product.getId()))).thenReturn(List.of());
            assertThrows(GenericException.class, single::run);
            assertThrows(GenericException.class, batch::run);
        });
        verify(dataScope, never()).checkDataPermission(anyString(), anyString(), anyList(), anyString());
        verify(dataScope, never()).hasDataPermission(anyString(), anyString(), anyString(), anyString());
        try (MockedStatic<PermissionUtils> ignored = mockPermissions()) {
            assertThrows(GenericException.class, batch::run);
        }
    }

    @Test
    void mixedProductSelectionCannotHideForeignOrMissingIds() {
        ProductResourceAccessContextProvider products = new ProductResourceAccessContextProvider();
        @SuppressWarnings("unchecked")
        BaseMapper<Product> productMapper = mock(BaseMapper.class);
        ReflectionTestUtils.setField(products, "productMapper", productMapper);
        register(List.of(products));
        Product own = new Product();
        own.setId("own-product");
        own.setOrganizationId("org");
        Product foreign = new Product();
        foreign.setId("foreign-product");
        foreign.setOrganizationId("other-org");
        when(productMapper.selectByIds(List.of(own.getId(), foreign.getId())))
                .thenReturn(List.of(own, foreign));
        when(productMapper.selectByIds(List.of(own.getId(), "missing"))).thenReturn(List.of(own));
        withRolePermission(() -> {
            assertThrows(GenericException.class, () -> service.checkBatchResourcePermission(
                    PermissionConstants.PRODUCT_MANAGEMENT_EXPORT, List.of(own.getId(), foreign.getId()),
                    FormKeyConstants.PRODUCT, "sales", "org"));
            assertThrows(GenericException.class, () -> service.checkBatchResourcePermission(
                    PermissionConstants.PRODUCT_MANAGEMENT_EXPORT, List.of(own.getId(), "missing"),
                    FormKeyConstants.PRODUCT, "sales", "org"));
            assertThrows(GenericException.class, () -> service.checkBatchResourcePermission(
                    PermissionConstants.PRODUCT_MANAGEMENT_EXPORT, List.of(own.getId()),
                    FormKeyConstants.PRODUCT, "sales", null));
        });
    }

    @ParameterizedTest
    @ValueSource(strings = { "customer-role", "clue-role", "other-owner", "other-org", "missing", "no-owner",
            "blank-id" })
    void leadConversionRejectsUnauthorizedSourcesBeforeWriting(String deniedReason) {
        // 客户新增的全部范围不能扩大线索编辑的本人范围。
        DeptDataPermissionDTO all = new DeptDataPermissionDTO();
        all.setAll(true);
        doReturn(all).when(dataScope).getDeptDataPermission("sales", "org",
                PermissionConstants.CUSTOMER_MANAGEMENT_ADD);
        switch (deniedReason) {
        case "other-owner" -> lead.setOwner("other-sales");
        case "other-org" -> lead.setOrganizationId("other-org");
        case "missing" -> when(leadMapper.selectByPrimaryKey(lead.getId())).thenReturn(null);
        case "no-owner" -> lead.setOwner(null);
        case "blank-id" -> conversionRequest.setClueId(" ");
        }
        try (MockedStatic<PermissionUtils> roles = mockPermissions()) {
            roles.when(() -> PermissionUtils.hasPermission(PermissionConstants.CUSTOMER_MANAGEMENT_ADD))
                    .thenReturn(!"customer-role".equals(deniedReason));
            roles.when(() -> PermissionUtils.hasPermission(PermissionConstants.LEAD_MANAGEMENT_UPDATE))
                    .thenReturn(!"clue-role".equals(deniedReason));
            assertConversionDenied();
        }
    }

    @ParameterizedTest
    @CsvSource({ "sales,", "other-sales,", "sales,NONE" })
    void authorizedLeadConversionChecksSourceBeforeCreatingCustomer(String owner, String transitionType) {
        lead.setOwner(owner);
        lead.setTransitionType(transitionType);
        if (!"sales".equals(owner)) {
            DeptDataPermissionDTO all = new DeptDataPermissionDTO();
            all.setAll(true);
            doReturn(all).when(dataScope).getDeptDataPermission("sales", "org",
                    PermissionConstants.LEAD_MANAGEMENT_UPDATE);
        }
        try (MockedStatic<PermissionUtils> roles = mockPermissions()) {
            roles.when(() -> PermissionUtils.hasPermission(PermissionConstants.CUSTOMER_MANAGEMENT_ADD))
                    .thenReturn(true);
            roles.when(() -> PermissionUtils.hasPermission(PermissionConstants.LEAD_MANAGEMENT_UPDATE))
                    .thenReturn(true);
            assertDoesNotThrow(() -> conversion.transitionCustomer(conversionRequest, "sales", "org"));
        }
        var order = inOrder(dataScope, customers, extLeadMapper);
        order.verify(dataScope).hasDataPermission("sales", "org", owner, PermissionConstants.LEAD_MANAGEMENT_UPDATE);
        order.verify(customers).add(conversionRequest, "sales", "org");
        // 转化关系由条件更新写入, 不再直接改内存对象后调用 leadMapper.update
        order.verify(extLeadMapper).updateTransitionIfAbsent(eq(lead.getId()), eq("org"), eq(FormKey.CUSTOMER.name()),
                eq("customer-id"), eq("sales"), anyLong());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaQueryWrapper<CustomerContact>> query = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(contactMapper).selectListByLambda(query.capture());
        assertEquals("org", query.getValue().getParams().get("organization_id_eq"));
        assertEquals(lead.getPhone(), query.getValue().getParams().get("phone_eq"));
    }

    @Test
    void leadAllScopeStillRejectsForeignAndIncompleteSelections() {
        DeptDataPermissionDTO all = new DeptDataPermissionDTO();
        all.setAll(true);
        doReturn(all).when(dataScope).getDeptDataPermission("sales", "org", "permission");
        withRolePermission(() -> {
            assertDoesNotThrow(() -> single("clue"));
            assertDoesNotThrow(() -> batch("clue"));
            lead.setOrganizationId("other-org");
            assertThrows(GenericException.class, () -> single("clue"));
            assertThrows(GenericException.class, () -> batch("clue"));
            lead.setOrganizationId("org");
            lead.setOwner(null);
            assertThrows(GenericException.class, () -> single("clue"));
            assertThrows(GenericException.class, () -> batch("clue"));
            lead.setOwner("sales");
            when(leadMapper.selectByIds(List.of(lead.getId(), "missing"))).thenReturn(List.of(lead));
            assertThrows(GenericException.class, () -> service.checkBatchResourcePermission("permission",
                    List.of(lead.getId(), "missing"), FormKeyConstants.LEAD, "sales", "org"));
            assertThrows(GenericException.class, () -> service.checkResourcePermission("permission",
                    lead.getId(), FormKeyConstants.LEAD, "sales", null));
        });
    }

    @ParameterizedTest
    @ValueSource(strings = { "role", "scope", "status" })
    void approvalTaskCannotReplaceLeadConversionPermission(String deniedReason) {
        ApprovalTask task = pendingTask("task-id");
        bindApprovalTask(task, pendingInstance(task));
        if ("scope".equals(deniedReason)) {
            lead.setOwner("other-sales");
        } else if ("status".equals(deniedReason)) {
            lead.setApprovalStatus("APPROVING");
            StatusPermissionDTO status = new StatusPermissionDTO();
            status.setApprovalStatus(lead.getApprovalStatus());
            status.setPermission(PermissionConstants.LEAD_MANAGEMENT_UPDATE);
            status.setEnabled(false);
            StatusPermissionSettingResponse setting = new StatusPermissionSettingResponse();
            setting.setStatusPermissions(List.of(status));
            ApprovalFlowService approvals = mock(ApprovalFlowService.class);
            when(approvals.getStatusPermissionsByFormType(FormKeyConstants.LEAD, "org")).thenReturn(setting);
            ReflectionTestUtils.setField(service, "approvalFlowService", approvals);
        }
        withApprovalTaskHeader(task.getId());
        try (MockedStatic<PermissionUtils> roles = mockPermissions()) {
            roles.when(() -> PermissionUtils.hasPermission(PermissionConstants.CUSTOMER_MANAGEMENT_ADD))
                    .thenReturn(true);
            roles.when(() -> PermissionUtils.hasPermission(PermissionConstants.LEAD_MANAGEMENT_UPDATE))
                    .thenReturn(!"role".equals(deniedReason));
            // 审批接口保留待办授权，转换接口必须继续检查普通业务权限。
            assertDoesNotThrow(() -> service.checkResourcePermission(PermissionConstants.LEAD_MANAGEMENT_UPDATE,
                    lead.getId(), FormKeyConstants.LEAD, "sales", "org"));
            assertConversionDenied();
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }

    @Test
    void onlyCurrentPendingTaskAuthorizesApprovalEdit() {
        ApprovalTask task = pendingTask("task-id");
        ApprovalInstance instance = pendingInstance(task);
        bindApprovalTask(task, instance);
        withApprovalTaskHeader(task.getId());

        try (MockedStatic<PermissionUtils> roles = mockPermissions()) {
            Runnable edit = () -> service.checkResourcePermission(PermissionConstants.LEAD_MANAGEMENT_UPDATE,
                    lead.getId(), FormKeyConstants.LEAD, "sales", "org");
            assertDoesNotThrow(edit::run);
            assertTrue(service.canEditDuringApproval(task.getId(), lead.getId(), FormKeyConstants.LEAD,
                    "sales", "org", true));
            assertFalse(service.canEditDuringApproval(task.getId(), lead.getId(), FormKeyConstants.CUSTOMER,
                    "sales", "org", true));
            assertFalse(service.canEditDuringApproval(task.getId(), lead.getId(), FormKeyConstants.LEAD,
                    "sales", "other-org", true));

            task.setAction("APPROVE");
            assertFalse(service.canEditDuringApproval(task.getId(), lead.getId(), FormKeyConstants.LEAD,
                    "sales", "org", true));
            assertThrows(GenericException.class, edit::run);
            task.setAction(null);

            task.setNodeRound(0);
            assertThrows(GenericException.class, edit::run);
            task.setNodeRound(1);
            task.setType(ApprovalTaskType.CC.name());
            assertThrows(GenericException.class, edit::run);
            task.setType(ApprovalTaskType.NL.name());
            task.setStatus(ApprovalStatus.APPROVED.name());
            assertThrows(GenericException.class, edit::run);
            task.setStatus(ApprovalStatus.APPROVING.name());
            instance.setApprovalStatus(ApprovalStatus.APPROVED.name());
            assertThrows(GenericException.class, edit::run);

            roles.when(() -> PermissionUtils.hasPermission(PermissionConstants.LEAD_MANAGEMENT_UPDATE))
                    .thenReturn(true);
            assertDoesNotThrow(edit::run);
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }

    @Test
    void approvalHistoryStillGrantsReadPermission() {
        ApprovalTask task = pendingTask("task-id");
        ApprovalInstance instance = pendingInstance(task);
        bindApprovalTask(task, instance);
        // 负责人不是本人且无角色权限位, 只能依赖处理中的待办授权
        lead.setOwner("other-sales");
        withApprovalTaskHeader(task.getId());

        try (MockedStatic<PermissionUtils> ignored = mockPermissions()) {
            Runnable check = () -> service.checkResourcePermission(PermissionConstants.LEAD_MANAGEMENT_READ,
                    lead.getId(), FormKeyConstants.LEAD, "sales", "org");

            assertTrue(service.hasApprovalTaskPermission(lead.getId(), "sales"));
            assertDoesNotThrow(check::run);

            // 已处理的待办仍可用于查看审批历史关联的业务数据
            task.setStatus(ApprovalStatus.APPROVED.name());
            assertTrue(service.hasApprovalTaskPermission(lead.getId(), "sales"));
            assertDoesNotThrow(check::run);

            // 审批实例已结束
            task.setStatus(ApprovalStatus.APPROVING.name());
            instance.setApprovalStatus(ApprovalStatus.APPROVED.name());
            assertDoesNotThrow(check::run);

            // 任务不在实例当前审批节点
            instance.setApprovalStatus(ApprovalStatus.APPROVING.name());
            instance.setCurrentNodeId("next-node");
            assertDoesNotThrow(check::run);

            // 抄送任务不代表审批权限
            instance.setCurrentNodeId(task.getNodeId());
            task.setType(ApprovalTaskType.CC.name());
            assertDoesNotThrow(check::run);
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { PermissionConstants.LEAD_MANAGEMENT_DELETE, PermissionConstants.LEAD_MANAGEMENT_TRANSFER,
            PermissionConstants.LEAD_MANAGEMENT_RECYCLE })
    void approvalTaskCannotAuthorizeDestructiveOperations(String permission) {
        ApprovalTask task = pendingTask("task-id");
        ApprovalInstance instance = pendingInstance(task);
        bindApprovalTask(task, instance);
        lead.setOwner("other-sales");
        withApprovalTaskHeader(task.getId());

        try (MockedStatic<PermissionUtils> roles = mockPermissions()) {
            // 待办仍可用于审批过程中的查看
            assertDoesNotThrow(() -> service.checkResourcePermission(PermissionConstants.LEAD_MANAGEMENT_READ,
                    lead.getId(), FormKeyConstants.LEAD, "sales", "org"));
            // 删除/转移/回收等操作不能凭待办 ID 跳过权限位与数据权限
            assertThrows(GenericException.class, () -> service.checkResourcePermission(permission,
                    lead.getId(), FormKeyConstants.LEAD, "sales", "org"));

            // 真正拥有权限的用户不受影响
            lead.setOwner("sales");
            roles.when(() -> PermissionUtils.hasPermission(permission)).thenReturn(true);
            DeptDataPermissionDTO self = new DeptDataPermissionDTO();
            self.setSelf(true);
            doReturn(self).when(dataScope).getDeptDataPermission("sales", "org", permission);
            assertDoesNotThrow(() -> service.checkResourcePermission(permission,
                    lead.getId(), FormKeyConstants.LEAD, "sales", "org"));
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void roleScopeStillAppliesWhenApprovalGrantIsIsolated(boolean taskGrant) {
        String permission = PermissionConstants.LEAD_MANAGEMENT_READ;
        if (taskGrant) {
            ApprovalTask task = pendingTask("task-id");
            bindApprovalTask(task, pendingInstance(task));
            withApprovalTaskHeader(task.getId());
            permission = PermissionConstants.LEAD_MANAGEMENT_UPDATE;
        } else {
            bindCommentMention("GET", true);
        }
        String rolePermission = permission;
        when(relatedPermissions.isIsolatedData(FormKeyConstants.LEAD, lead.getId(), "sales", "org")).thenReturn(true);
        try (MockedStatic<PermissionUtils> roles = mockPermissions()) {
            Runnable check = () -> service.checkResourcePermission(
                    rolePermission, lead.getId(), FormKeyConstants.LEAD, "sales", "org");
            assertThrows(GenericException.class, check::run);
            roles.when(() -> PermissionUtils.hasPermission(rolePermission)).thenReturn(true);
            doReturn(true).when(dataScope).hasDataPermission("sales", "org", lead.getOwner(), rolePermission);
            assertDoesNotThrow(check::run);
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void effectiveCommentMentionGrantsOnlyTheMentionedResourceReadWithoutRolePermission(boolean header) {
        bindCommentMention("GET", header);
        try (MockedStatic<PermissionUtils> roles = mockPermissions()) {
            assertTrue(service.hasApprovalCommentMentionPermission(lead.getId(), "sales", "org"));
            assertTrue(service.hasApprovalViewPermission(lead.getId(), "sales", "org"));
            assertDoesNotThrow(() -> service.checkResourcePermission(PermissionConstants.LEAD_MANAGEMENT_READ,
                    lead.getId(), FormKeyConstants.LEAD, "sales", "org"));
            roles.verifyNoInteractions();
        }
    }

    @ParameterizedTest
    @CsvSource({
            "custom-form-a, false", "custom-form-a, true",
            "customer, false", "customer, true",
            "clue, false", "clue, true",
            "opportunity, false", "opportunity, true",
            "quotation, false", "quotation, true",
            "contract, false", "contract, true",
            "invoice, false", "invoice, true",
            "order, false", "order, true"
    })
    void changeLogAcceptsApprovalReadGrantWithoutRolePermission(String formType, boolean taskGrant) {
        ResourceAccessContextProvider provider = mock(ResourceAccessContextProvider.class);
        ResourceAccessContext context = new ResourceAccessContext();
        context.setOwnerId("other-sales");
        when(provider.getFormType()).thenReturn(formType);
        when(provider.getAccessContext(anyString(), eq("org"))).thenReturn(context);
        register(List.of(provider));

        ApprovalTask task = pendingTask("task-id");
        ApprovalInstance instance = pendingInstance(task);
        String resourceId = formType + "-id";
        instance.setResourceId(resourceId);
        instance.setType(formType);
        MockHttpServletRequest request = new MockHttpServletRequest("POST",
                "/change/log/" + formType + "/" + resourceId + "/list");
        if (taskGrant) {
            bindApprovalTask(task, instance);
            request.addParameter("approvalTaskId", task.getId());
        } else {
            when(commentMentions.selectMentionInstance("mention-id", "sales", "org")).thenReturn(instance);
            request.addParameter("commentMentionId", "mention-id");
        }
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        CsPermissionAspect aspect = new CsPermissionAspect();
        ReflectionTestUtils.setField(aspect, "resourcePermissionService", service);
        ChangeLogService logs = mock(ChangeLogService.class);
        List<ChangeLogResponse> history = List.of(new ChangeLogResponse());
        when(logs.list(formType, resourceId, "org")).thenReturn(history);
        ChangeLogController controller = new ChangeLogController();
        ReflectionTestUtils.setField(controller, "changeLogService", logs);
        ReflectionTestUtils.setField(controller, "resourcePermissionService", service);
        AspectJProxyFactory factory = new AspectJProxyFactory(controller);
        factory.addAspect(aspect);
        ChangeLogController endpoint = factory.getProxy();
        Function<String, List<ChangeLogResponse>> query = switch (formType) {
        case "custom-form-a" -> id -> endpoint.customFormList(formType, id);
        case FormKeyConstants.CUSTOMER -> endpoint::customerList;
        case FormKeyConstants.LEAD -> endpoint::leadList;
        case FormKeyConstants.OPPORTUNITY -> endpoint::opportunityList;
        case FormKeyConstants.QUOTATION -> endpoint::quotationList;
        case FormKeyConstants.CONTRACT -> endpoint::contractList;
        case FormKeyConstants.INVOICE -> endpoint::invoiceList;
        case FormKeyConstants.ORDER -> endpoint::orderList;
        default -> throw new IllegalArgumentException(formType);
        };

        try (var roles = mockPermissions();
                var session = mockStatic(SessionUtils.class, withSettings().mockMaker(MockMakers.INLINE));
                var org = mockStatic(OrganizationContext.class, withSettings().mockMaker(MockMakers.INLINE))) {
            session.when(SessionUtils::getUserId).thenReturn("sales");
            org.when(OrganizationContext::getOrganizationId).thenReturn("org");
            assertEquals(history, query.apply(resourceId));
            assertThrows(GenericException.class, () -> query.apply("other-id"));
            if (!taskGrant) {
                instance.setType(FormKeyConstants.CONTACT);
                assertThrows(GenericException.class, () -> query.apply(resourceId));
                instance.setType(formType);
            }
            when(relatedPermissions.isIsolatedData(formType, resourceId, "sales", "org")).thenReturn(true);
            assertThrows(GenericException.class, () -> query.apply(resourceId));
            verify(logs).list(formType, resourceId, "org");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {PermissionConstants.LEAD_MANAGEMENT_UPDATE, PermissionConstants.LEAD_MANAGEMENT_DELETE,
            PermissionConstants.LEAD_MANAGEMENT_TRANSFER})
    void commentMentionCannotAuthorizeWritesEvenOnGetRequests(String permission) {
        bindCommentMention("GET", true);
        try (MockedStatic<PermissionUtils> ignored = mockPermissions()) {
            assertThrows(GenericException.class, () -> service.checkResourcePermission(permission,
                    lead.getId(), FormKeyConstants.LEAD, "sales", "org"));
        }
        verifyNoInteractions(commentMentions);
    }

    @Test
    void checkResourcePermissionWithoutApprovalStatusStillChecksRoleAndDataScope() {
        lead.setApprovalStatus(ApprovalStatus.APPROVING.name());
        StatusPermissionDTO status = new StatusPermissionDTO();
        status.setApprovalStatus(lead.getApprovalStatus());
        status.setPermission(PermissionConstants.LEAD_MANAGEMENT_UPDATE);
        status.setEnabled(false);
        StatusPermissionSettingResponse setting = new StatusPermissionSettingResponse();
        setting.setStatusPermissions(List.of(status));
        ApprovalFlowService approvals = mock(ApprovalFlowService.class);
        when(approvals.getStatusPermissionsByFormType(FormKeyConstants.LEAD, "org")).thenReturn(setting);
        ReflectionTestUtils.setField(service, "approvalFlowService", approvals);

        try (MockedStatic<PermissionUtils> roles = mockPermissions()) {
            roles.when(() -> PermissionUtils.hasPermission(PermissionConstants.LEAD_MANAGEMENT_UPDATE)).thenReturn(true);
            assertThrows(GenericException.class, () -> service.checkResourcePermission(
                    PermissionConstants.LEAD_MANAGEMENT_UPDATE, lead.getId(), FormKeyConstants.LEAD, "sales", "org"));
            assertDoesNotThrow(() -> service.checkResourcePermissionWithoutApprovalStatus(
                    PermissionConstants.LEAD_MANAGEMENT_UPDATE, lead.getId(), FormKeyConstants.LEAD, "sales", "org"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"unknown", "other-user", "other-org", "other-resource", "no-context", "POST"})
    void rejectsCommentMentionOutsideItsUserOrganizationResourceOrGetContext(String reason) {
        bindCommentMention("POST".equals(reason) ? "POST" : "GET", true);
        String resourceId = "other-resource".equals(reason) ? "another-resource" : lead.getId();
        String userId = "other-user".equals(reason) ? "other-user" : "sales";
        String orgId = "other-org".equals(reason) ? "other-org" : "org";
        if ("unknown".equals(reason)) {
            when(commentMentions.selectMentionInstance("mention-id", "sales", "org")).thenReturn(null);
        } else if ("no-context".equals(reason)) {
            RequestContextHolder.resetRequestAttributes();
        }
        try (MockedStatic<PermissionUtils> ignored = mockPermissions()) {
            assertFalse(service.hasApprovalCommentMentionPermission(resourceId, userId, orgId));
            assertThrows(GenericException.class, () -> service.checkResourcePermission(PermissionConstants.LEAD_MANAGEMENT_READ,
                    resourceId, FormKeyConstants.LEAD, userId, orgId));
        }
    }

    @Test
    void removingMentionImmediatelyRevokesItsReadGrantAndDoesNotAuthorizeBatchReads() {
        bindCommentMention("GET", true);
        try (MockedStatic<PermissionUtils> ignored = mockPermissions()) {
            assertDoesNotThrow(() -> service.checkResourcePermission(PermissionConstants.LEAD_MANAGEMENT_READ,
                    lead.getId(), FormKeyConstants.LEAD, "sales", "org"));
            assertThrows(GenericException.class, () -> service.checkBatchResourcePermission(PermissionConstants.LEAD_MANAGEMENT_READ,
                    List.of(lead.getId()), FormKeyConstants.LEAD, "sales", "org"));

            when(commentMentions.selectMentionInstance("mention-id", "sales", "org")).thenReturn(null);
            assertFalse(service.hasApprovalViewPermission(lead.getId(), "sales", "org"));
            assertThrows(GenericException.class, () -> service.checkResourcePermission(PermissionConstants.LEAD_MANAGEMENT_READ,
                    lead.getId(), FormKeyConstants.LEAD, "sales", "org"));
        }
    }

    @Test
    void initiatedCustomerLogRequiresCurrentCollaboration() {
        ResourceAccessContextProvider provider = mock(ResourceAccessContextProvider.class);
        ResourceAccessContext context = new ResourceAccessContext();
        context.setOwnerId("other-sales");
        when(provider.getFormType()).thenReturn(FormKeyConstants.CUSTOMER);
        when(provider.getAccessContext("record", "org")).thenReturn(context);
        register(List.of(provider));
        String read = PermissionConstants.CUSTOMER_MANAGEMENT_READ;
        Runnable check = () -> service.checkResourcePermission(read, "record", FormKeyConstants.CUSTOMER,
                "sales", "org", true);
        try (var ignored = mockPermissions()) {
            ApprovalInstance instance = bindInitiatedChangeLog(FormKeyConstants.CUSTOMER);
            assertThrows(GenericException.class, check::run);
            when(provider.hasAdditionalDataPermission(read, "record", "sales")).thenReturn(true);
            assertDoesNotThrow(check::run);
            assertThrows(GenericException.class, () -> service.checkResourcePermission(read, "record",
                    FormKeyConstants.CUSTOMER, "sales", "org"));
            context.setApprovalStatus(ApprovalStatus.APPROVING.name());
            StatusPermissionDTO status = new StatusPermissionDTO();
            status.setApprovalStatus(context.getApprovalStatus());
            status.setPermission(read);
            status.setEnabled(false);
            StatusPermissionSettingResponse setting = new StatusPermissionSettingResponse();
            setting.setStatusPermissions(List.of(status));
            ApprovalFlowService approvals = mock(ApprovalFlowService.class);
            when(approvals.getStatusPermissionsByFormType(FormKeyConstants.CUSTOMER, "org")).thenReturn(setting);
            ReflectionTestUtils.setField(service, "approvalFlowService", approvals);
            assertThrows(GenericException.class, check::run);
            context.setApprovalStatus(null);
            instance.setSubmitterId("other-sales");
            assertThrows(GenericException.class, check::run);
            instance.setSubmitterId("sales");
            when(relatedPermissions.isIsolatedData(FormKeyConstants.CUSTOMER, "record", "sales", "org"))
                    .thenReturn(true);
            assertThrows(GenericException.class, check::run);
        }
    }

    @Test
    void initiatedCustomFormLogRequiresCurrentRelatedRead() {
        CustomFormService forms = new CustomFormService();
        @SuppressWarnings("unchecked")
        BaseMapper<CustomForm> formMapper = mock(BaseMapper.class);
        ReflectionTestUtils.setField(forms, "customFormMapper", formMapper);
        ReflectionTestUtils.setField(service, "customFormService", forms);
        CustomForm form = new CustomForm();
        form.setOrganizationId("org");
        form.setEnable(true);
        when(formMapper.selectByPrimaryKey("form-a")).thenReturn(form);
        Runnable check = () -> service.checkCustomFormChangeLogPermission("form-a", "record", "sales", "org");
        try (var ignored = mockPermissions()) {
            ApprovalInstance instance = bindInitiatedChangeLog("form-a");
            assertThrows(GenericException.class, check::run);
            when(relatedPermissions.hasRelatedReadPermission("form-a", "record", "sales", "org")).thenReturn(true);
            assertDoesNotThrow(check::run);
            form.setEnable(false);
            assertThrows(GenericException.class, check::run);
            form.setEnable(true);
            instance.setType("form-b");
            assertThrows(GenericException.class, check::run);
            instance.setType("form-a");
            instance.setId("another-instance");
            assertThrows(GenericException.class, check::run);
            instance.setId("instance-id");
            RequestContextHolder.resetRequestAttributes();
            assertThrows(GenericException.class, check::run);
        }
    }

    private ApprovalInstance bindInitiatedChangeLog(String formType) {
        ApprovalInstance instance = pendingInstance(pendingTask("task-id"));
        instance.setResourceId("record");
        instance.setType(formType);
        instance.setSubmitterId("sales");
        ExtApprovalInstanceMapper instances = mock(ExtApprovalInstanceMapper.class);
        when(instances.selectInstancesByResourceId("record", "org")).thenReturn(List.of(instance));
        ReflectionTestUtils.setField(service, "extApprovalInstanceMapper", instances);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/change/log/" + formType + "/record/list");
        request.addParameter("approvalInstanceId", instance.getId());
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        return instance;
    }

    @Test
    void customFormChangeLogKeepsOrdinaryReadPermissionWithoutApproval() {
        try (var roles = mockPermissions()) {
            assertThrows(GenericException.class,
                    () -> service.checkCustomFormChangeLogPermission("form-a", "record", "sales", "org"));
            roles.when(() -> PermissionUtils.hasPermission(PermissionConstants.CUSTOM_FORM_READ)).thenReturn(true);
            assertDoesNotThrow(() -> service.checkCustomFormChangeLogPermission("form-a", "record", "sales", "org"));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void customFormChangeLogRequiresMatchingFormUserAndOrganization(boolean taskGrant) {
        ApprovalInstance instance;
        if (taskGrant) {
            ApprovalTask task = pendingTask("task-id");
            instance = pendingInstance(task);
            bindApprovalTask(task, instance);
            withApprovalTaskHeader(task.getId());
        } else {
            instance = bindCommentMention("POST", false);
        }
        instance.setType("form-a");
        instance.setResourceId("record");

        try (var ignored = mockPermissions()) {
            assertThrows(GenericException.class,
                    () -> service.checkCustomFormChangeLogPermission("form-b", "record", "sales", "org"));
            assertThrows(GenericException.class,
                    () -> service.checkCustomFormChangeLogPermission("form-a", "record", "another-user", "org"));
            assertThrows(GenericException.class,
                    () -> service.checkCustomFormChangeLogPermission("form-a", "record", "sales", "another-org"));
            instance.setType(FormKeyConstants.LEAD);
            assertThrows(GenericException.class,
                    () -> service.checkCustomFormChangeLogPermission(FormKeyConstants.LEAD, "record", "sales", "org"));
        }
    }

    @Test
    void commentMentionFormPermissionIsLimitedToTheInstancesCustomForm() {
        ApprovalInstance instance = bindCommentMention("GET", false);
        instance.setType("custom-form-a");

        assertTrue(service.hasApprovalCommentMentionFormPermission("custom-form-a", "sales", "org"));
        assertFalse(service.hasApprovalCommentMentionFormPermission("custom-form-b", "sales", "org"));
        assertFalse(service.hasApprovalCommentMentionFormPermission("custom-form-a", "sales", "other-org"));

        instance.setType(FormKeyConstants.CONTRACT);
        assertFalse(service.hasApprovalCommentMentionFormPermission(FormKeyConstants.CONTRACT, "sales", "org"));
    }

    @Test
    void commentMentionCannotReadAnotherResourceTypeWithTheSameResourceId() {
        ApprovalInstance instance = bindCommentMention("GET", true);
        instance.setType(FormKeyConstants.CUSTOMER);
        try (MockedStatic<PermissionUtils> ignored = mockPermissions()) {
            assertFalse(service.hasApprovalViewPermission(lead.getId(), "sales", "org", FormKeyConstants.LEAD));
            assertThrows(GenericException.class, () -> service.checkResourcePermission(PermissionConstants.LEAD_MANAGEMENT_READ,
                    lead.getId(), FormKeyConstants.LEAD, "sales", "org"));
        }
    }

    private ApprovalInstance bindCommentMention(String method, boolean header) {
        ApprovalInstance instance = new ApprovalInstance();
        instance.setId("mentioned-instance");
        instance.setResourceId(lead.getId());
        instance.setType(FormKeyConstants.LEAD);
        when(commentMentions.selectMentionInstance("mention-id", "sales", "org")).thenReturn(instance);
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/clue/get/" + lead.getId());
        if (header) {
            request.addHeader("Approval-Comment-Mention-Id", "mention-id");
        } else {
            request.addParameter("commentMentionId", "mention-id");
        }
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        return instance;
    }

    private ApprovalTask pendingTask(String taskId) {
        ApprovalTask task = new ApprovalTask();
        task.setId(taskId);
        task.setApproverId("sales");
        task.setInstanceId("instance-id");
        task.setNodeId("node-id");
        task.setNodeRound(1);
        task.setStatus(ApprovalStatus.APPROVING.name());
        task.setType(ApprovalTaskType.NL.name());
        return task;
    }

    private ApprovalInstance pendingInstance(ApprovalTask task) {
        ApprovalInstance instance = new ApprovalInstance();
        instance.setId(task.getInstanceId());
        instance.setType(FormKeyConstants.LEAD);
        instance.setResourceId(lead.getId());
        instance.setApprovalStatus(ApprovalStatus.APPROVING.name());
        instance.setCurrentNodeId(task.getNodeId());
        return instance;
    }

    private void bindApprovalTask(ApprovalTask task, ApprovalInstance instance) {
        @SuppressWarnings("unchecked")
        BaseMapper<ApprovalTask> taskMapper = mock(BaseMapper.class);
        @SuppressWarnings("unchecked")
        BaseMapper<ApprovalInstance> instanceMapper = mock(BaseMapper.class);
        when(taskMapper.selectByPrimaryKey(task.getId())).thenReturn(task);
        when(instanceMapper.selectByPrimaryKey(instance.getId())).thenReturn(instance);
        ReflectionTestUtils.setField(service, "approvalTaskMapper", taskMapper);
        ReflectionTestUtils.setField(service, "approvalInstanceMapper", instanceMapper);
        ExtApprovalInstanceMapper instances = mock(ExtApprovalInstanceMapper.class);
        when(instances.selectByTaskId(task.getId(), "org")).thenReturn(instance);
        when(instances.selectByTaskIdForUpdate(task.getId(), "org")).thenReturn(instance);
        when(instances.getNodeRound(instance.getId(), task.getNodeId())).thenReturn(task.getNodeRound());
        ReflectionTestUtils.setField(service, "extApprovalInstanceMapper", instances);
    }

    private void withApprovalTaskHeader(String taskId) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Approval-Task-Id", taskId);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    private void assertConversionDenied() {
        GenericException error = assertThrows(GenericException.class,
                () -> conversion.transitionCustomer(conversionRequest, "sales", "org"));
        var code = error.getErrorCode();
        assertTrue(code == CrmHttpResultCode.FORBIDDEN || code == CrmHttpResultCode.DATA_PERMISSION_FORBIDDEN_ERROR,
                () -> "Unexpected permission error code: " + code);
        verifyNoInteractions(customers, contactMapper, notices, extLeadMapper);
        assertNull(lead.getTransitionId());
    }
}
