package cn.cordys.crm.customer.controller;

import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.dto.ExportDTO;
import cn.cordys.common.dto.condition.FilterCondition;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.permission.RelatedResourcePermissionService;
import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.service.DataScopeService;
import cn.cordys.common.statistic.ListStatisticRequest;
import cn.cordys.common.statistic.ListStatisticRequest.AggregateField;
import cn.cordys.common.statistic.ListStatisticRequest.Method;
import cn.cordys.common.statistic.ListStatisticService;
import cn.cordys.common.util.JSON;
import cn.cordys.common.utils.ConditionFilterUtils;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.contract.dto.response.CustomerPaymentRecordStatisticResponse;
import cn.cordys.crm.contract.dto.response.CustomerContractStatisticResponse;
import cn.cordys.crm.contract.dto.response.CustomerInvoiceStatisticResponse;
import cn.cordys.crm.contract.mapper.ExtContractMapper;
import cn.cordys.crm.contract.mapper.ExtContractPaymentRecordMapper;
import cn.cordys.crm.contract.service.ContractInvoiceService;
import cn.cordys.crm.contract.service.ContractPaymentRecordService;
import cn.cordys.crm.contract.service.ContractService;
import cn.cordys.crm.customer.dto.request.CustomerContractPaymentRecordStatisticRequest;
import cn.cordys.crm.opportunity.controller.OpportunityController;
import cn.cordys.crm.opportunity.dto.request.OpportunityExportSelectRequest;
import cn.cordys.crm.opportunity.service.OpportunityExportService;
import cn.cordys.crm.order.dto.response.OrderStatisticResponse;
import cn.cordys.crm.order.service.OrderService;
import cn.cordys.crm.system.dto.field.InputNumberField;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.security.SessionUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CustomerBusinessTabPermissionTest {
    private final CustomerController controller = new CustomerController();
    private final RelatedResourcePermissionService related = mock(RelatedResourcePermissionService.class);
    private final ResourcePermissionService permissions = mock(ResourcePermissionService.class);
    private final DataScopeService dataScope = mock(DataScopeService.class);
    private MockedStatic<SessionUtils> sessions;
    private MockedStatic<OrganizationContext> organizations;

    @BeforeEach
    void setUpCurrentUserAndPermissionDependencies() {
        sessions = mockStatic(SessionUtils.class);
        sessions.when(SessionUtils::getUserId).thenReturn("user-a");
        organizations = mockStatic(OrganizationContext.class);
        organizations.when(OrganizationContext::getOrganizationId).thenReturn("org-a");
        ReflectionTestUtils.setField(controller, "relatedResourcePermissionService", related);
        ReflectionTestUtils.setField(controller, "resourcePermissionService", permissions);
        ReflectionTestUtils.setField(controller, "dataScopeService", dataScope);
        when(related.mergeCustomerTabDataPermission(any(), any(), any())).thenCallRealMethod();
    }

    @AfterEach
    void closeStaticSessions() {
        organizations.close();
        sessions.close();
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void businessTabsUseCollaborativeScopeAndRetainFunctionalPermissions(boolean self) {
        DeptDataPermissionDTO scope = new DeptDataPermissionDTO();
        scope.setAll(!self);
        scope.setSelf(self);
        when(related.getCustomerTabDataPermission("customer-a", "user-a", "org-a")).thenReturn(scope);

        for (String permission : List.of(PermissionConstants.OPPORTUNITY_MANAGEMENT_READ,
                PermissionConstants.CONTRACT_READ, PermissionConstants.CONTRACT_PAYMENT_PLAN_READ,
                PermissionConstants.CONTRACT_PAYMENT_RECORD_READ, PermissionConstants.CONTRACT_INVOICE_READ,
                PermissionConstants.ORDER_READ)) {
            assertSame(scope, ReflectionTestUtils.invokeMethod(controller, "getRelatedDataPermission",
                    "customer-a", "ALL", permission));
            verify(permissions).checkPermission(permission);
            verify(dataScope).getDeptDataPermission("user-a", "org-a", "ALL", permission);
        }
    }

    @Test
    void customerOwnerUsesRelatedBusinessFunctionalPermission() {
        DeptDataPermissionDTO scope = new DeptDataPermissionDTO();
        scope.setAll(true);
        when(related.getCustomerTabDataPermission("customer-a", "user-a", "org-a")).thenReturn(scope);
        when(related.isOwner(FormKey.CUSTOMER.getKey(), "customer-a", "user-a", "org-a")).thenReturn(true);

        assertSame(scope, ReflectionTestUtils.invokeMethod(controller, "getRelatedDataPermission",
                "customer-a", "ALL", PermissionConstants.CONTRACT_READ));
        verifyNoInteractions(permissions);
        verify(dataScope).getDeptDataPermission("user-a", "org-a", "ALL", PermissionConstants.CONTRACT_READ);
    }

    @Test
    void collaborativeMemberWithoutBusinessReadPermissionIsDenied() {
        DeptDataPermissionDTO scope = new DeptDataPermissionDTO();
        scope.setAll(true);
        when(related.getCustomerTabDataPermission("customer-a", "user-a", "org-a")).thenReturn(scope);
        doThrow(new GenericException(CrmHttpResultCode.FORBIDDEN)).when(permissions)
                .checkPermission(PermissionConstants.CONTRACT_READ);

        GenericException exception = assertThrows(GenericException.class,
                () -> ReflectionTestUtils.invokeMethod(controller, "getRelatedDataPermission",
                        "customer-a", "ALL", PermissionConstants.CONTRACT_READ));

        assertEquals(CrmHttpResultCode.FORBIDDEN, exception.getErrorCode());
        verifyNoInteractions(dataScope);
    }

    @Test
    void nonOwnerAndNonCollaboratorUsesBusinessRoleDataScope() {
        DeptDataPermissionDTO scope = new DeptDataPermissionDTO();
        when(dataScope.getDeptDataPermission("user-a", "org-a", "ALL", PermissionConstants.CONTRACT_READ))
                .thenReturn(scope);

        assertSame(scope, ReflectionTestUtils.invokeMethod(controller, "getRelatedDataPermission",
                "customer-a", "ALL", PermissionConstants.CONTRACT_READ));
        verify(permissions).checkPermission(PermissionConstants.CONTRACT_READ);
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void orderStatisticFixesRelatedCustomerAndUsesTabScope(boolean self) {
        OrderService orders = mock(OrderService.class);
        ReflectionTestUtils.setField(controller, "orderService", orders);
        DeptDataPermissionDTO scope = new DeptDataPermissionDTO();
        scope.setAll(!self);
        scope.setSelf(self);
        when(related.getCustomerTabDataPermission("customer-a", "user-a", "org-a")).thenReturn(scope);
        ListStatisticRequest request = new ListStatisticRequest();
        request.setAggregateFields(List.of(new AggregateField("amount", Set.of(Method.MAX))));
        request.setViewId("role-view");
        request.setKeyword("订单");
        FilterCondition filter = new FilterCondition();
        filter.setName("customerId");
        filter.setOperator(FilterCondition.CombineConditionOperator.EQUALS.name());
        filter.setValue("other-customer");
        request.setFilters(List.of(filter));
        OrderStatisticResponse response = new OrderStatisticResponse();
        when(orders.searchStatistic(request, "user-a", "org-a", scope)).thenReturn(response);

        try (MockedStatic<ConditionFilterUtils> conditions = mockStatic(ConditionFilterUtils.class)) {
            conditions.when(() -> ConditionFilterUtils.getValidConditions(any()))
                    .thenCallRealMethod();

            assertSame(response, controller.calculateCustomerOrderStatistic("customer-a", request));

            conditions.verify(() -> ConditionFilterUtils.parseCondition(request, FormKey.ORDER.getKey()));
            assertEquals("ALL", request.getViewId());
            assertEquals("订单", request.getKeyword());
            assertEquals("amount", request.getAggregateFields().getFirst().fieldId());
            assertEquals(2, request.getFilters().size());
            assertSame(filter, request.getFilters().getFirst());
            FilterCondition customer = request.getFilters().getLast();
            assertEquals("customerId", customer.getName());
            assertEquals("EQUALS", customer.getOperator());
            assertEquals("customer-a", customer.getValue());
        }
        verify(orders).searchStatistic(request, "user-a", "org-a", scope);
        verify(permissions).checkPermission(PermissionConstants.ORDER_READ);
        verify(dataScope).getDeptDataPermission("user-a", "org-a", "ALL", PermissionConstants.ORDER_READ);
    }

    @Test
    void customerContractPostFiltersByPathAndGetKeepsTimelineResponse() throws Exception {
        var mapper = mock(ExtContractMapper.class);
        var contracts = new ContractService();
        ReflectionTestUtils.setField(contracts, "extContractMapper", mapper);
        ReflectionTestUtils.setField(contracts, "listStatisticService", statistics(FormKey.CONTRACT));
        ReflectionTestUtils.setField(controller, "contractService", contracts);
        var scope = new DeptDataPermissionDTO();
        scope.setSelf(true);
        when(related.getCustomerTabDataPermission("customer-a", "user-a", "org-a")).thenReturn(scope);
        var old = new CustomerContractStatisticResponse();
        old.setTotalAmount(BigDecimal.TEN);
        when(mapper.calculateContractStatisticByCustomerId("customer-a", "user-a", "org-a", scope)).thenReturn(old);
        var amount = new BigDecimal("123456789.123456789");
        when(mapper.aggregateList(any(), eq("org-a"), eq("user-a"), same(scope), any()))
                .thenReturn(Map.of("amount", amount, "v0_MIN", BigDecimal.ZERO));
        var mvc = MockMvcBuilders.standaloneSetup(controller).build();
        String url = "/account/contract/statistic/customer-a";
        mvc.perform(get(url)).andExpect(status().isOk()).andExpect(jsonPath("$.totalAmount").value(10))
                .andExpect(jsonPath("$.aggregateValues").doesNotHaveJsonPath());
        try (var conditions = mockStatic(ConditionFilterUtils.class)) {
            conditions.when(() -> ConditionFilterUtils.getValidConditions(any())).thenCallRealMethod();
            var result = mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content("""
                    {"keyword":"contract","filters":[{"name":"customerId","operator":"EQUALS","value":"other"}],
                     "aggregateFields":[{"fieldId":"custom","methods":["MIN"]}]}
                    """)).andExpect(status().isOk()).andExpect(jsonPath("$.aggregateValues.custom.MIN").value(0))
                    .andReturn();
            assertEquals(amount, JSON.parseObject(result.getResponse().getContentAsString(),
                    CustomerContractStatisticResponse.class).getTotalAmount());
            var request = ArgumentCaptor.forClass(ListStatisticRequest.class);
            verify(mapper).aggregateList(request.capture(), eq("org-a"), eq("user-a"), same(scope), any());
            assertEquals("ALL", request.getValue().getViewId());
            assertEquals("contract", request.getValue().getKeyword());
            assertEquals(List.of("other", "customer-a"),
                    request.getValue().getFilters().stream().map(FilterCondition::getValue).toList());
            conditions.verify(() -> ConditionFilterUtils.parseCondition(request.getValue(), FormKey.CONTRACT.getKey()));
        }
    }

    @Test
    void customerPaymentAddsOnlyRequestedValuesToExistingAmounts() {
        var mapper = mock(ExtContractPaymentRecordMapper.class);
        var records = new ContractPaymentRecordService();
        ReflectionTestUtils.setField(records, "extContractPaymentRecordMapper", mapper);
        ReflectionTestUtils.setField(records, "listStatisticService", statistics(FormKey.CONTRACT_PAYMENT_RECORD));
        var scope = new DeptDataPermissionDTO();
        var request = new CustomerContractPaymentRecordStatisticRequest();
        request.setCustomerId("customer-a");
        request.setContractId("contract-a");
        var old = new CustomerPaymentRecordStatisticResponse();
        old.setTotalAmount(BigDecimal.TEN);
        old.setReceivedAmount(BigDecimal.ONE);
        old.setPendingAmount(BigDecimal.valueOf(9));
        when(mapper.sumCustomerRecordAmount(request, "user-a", "org-a", scope)).thenReturn(old);
        var timeline = records.sumCustomerPaymentAmount(request, "user-a", "org-a", scope);
        assertFalse(JSON.toJSONString(timeline).contains("aggregateValues"));

        request.setAggregateFields(List.of(new AggregateField("custom", Set.of(Method.SUM))));
        when(mapper.aggregateList(same(request), eq("org-a"), eq("user-a"), same(scope), any()))
                .thenReturn(Map.of("v0_SUM", BigDecimal.valueOf(24)));
        var result = records.sumCustomerPaymentAmount(request, "user-a", "org-a", scope);
        assertFalse(JSON.toJSONString(timeline).contains("aggregateValues"));
        assertEquals(Map.of("custom", Map.of("SUM", BigDecimal.valueOf(24))), result.getAggregateValues());
        assertEquals(BigDecimal.TEN, result.getTotalAmount());
        assertEquals(BigDecimal.ONE, result.getReceivedAmount());
        assertEquals(BigDecimal.valueOf(9), result.getPendingAmount());
    }

    private ListStatisticService statistics(FormKey form) {
        var number = new InputNumberField();
        number.setId("custom");
        number.setReadable(true);
        var config = new ModuleFormConfigDTO();
        config.setFields(List.of(number));
        var cache = mock(ModuleFormCacheService.class);
        when(cache.getConfig(form.getKey(), "org-a")).thenReturn(config);
        return new ListStatisticService(cache);
    }

    @Test
    void customerInvoiceStatisticPassesInvoiceAndContractVisibilityScopes() {
        ContractInvoiceService invoices = mock(ContractInvoiceService.class);
        ContractService contracts = mock(ContractService.class);
        ReflectionTestUtils.setField(controller, "contractInvoiceService", invoices);
        ReflectionTestUtils.setField(controller, "contractService", contracts);
        DeptDataPermissionDTO scope = new DeptDataPermissionDTO();
        scope.setSelf(true);
        when(related.getCustomerTabDataPermission("customer-a", "user-a", "org-a")).thenReturn(scope);
        when(invoices.calculateCustomerInvoiceAmount("customer-a", "user-a", "org-a", scope))
                .thenReturn(BigDecimal.TEN);
        CustomerContractStatisticResponse total = new CustomerContractStatisticResponse();
        total.setTotalAmount(BigDecimal.valueOf(100));
        when(contracts.calculateContractStatisticByCustomerId("customer-a", "user-a", "org-a", scope))
                .thenReturn(total);

        CustomerInvoiceStatisticResponse response = controller.calculateCustomerInvoiceStatistic("customer-a");

        assertEquals(BigDecimal.TEN, response.getInvoicedAmount());
        assertEquals(BigDecimal.valueOf(90), response.getUninvoicedAmount());
        verify(permissions).checkPermission(PermissionConstants.CONTRACT_INVOICE_READ);
        verify(permissions).checkPermission(PermissionConstants.CONTRACT_READ);
        verify(dataScope).getDeptDataPermission("user-a", "org-a", "ALL", PermissionConstants.CONTRACT_INVOICE_READ);
        verify(dataScope).getDeptDataPermission("user-a", "org-a", "ALL", PermissionConstants.CONTRACT_READ);
    }

    @Test
    void opportunitySelectionUsesTheSameMergedScopeAsTheCustomerTab() {
        var exports = mock(OpportunityExportService.class);
        var roleScope = new DeptDataPermissionDTO();
        roleScope.setSelf(true);
        var collaborationScope = new DeptDataPermissionDTO();
        collaborationScope.setAll(true);
        collaborationScope.setExcludedOwnerIds(Set.of("isolated-owner"));
        String permission = PermissionConstants.OPPORTUNITY_MANAGEMENT_READ;
        when(dataScope.getDeptDataPermission("user-a", "org-a", "ALL", permission)).thenReturn(roleScope);
        when(related.getCustomerTabDataPermission("customer-a", "user-a", "org-a")).thenReturn(collaborationScope);
        var request = new OpportunityExportSelectRequest();
        request.setCustomerId("customer-a");
        request.setViewId("COLLABORATION_VISIBLE");
        request.setIds(List.of("mine", "collaborative", "isolated", "other-customer", "approval-denied"));

        opportunityController(exports).opportunityExportSelect(request);

        verify(permissions).checkResourcePermission(PermissionConstants.CUSTOMER_MANAGEMENT_READ,
                "customer-a", FormKey.CUSTOMER.getKey(), "user-a", "org-a");
        var captured = ArgumentCaptor.forClass(ExportDTO.class);
        verify(exports).exportSelectWithMergeStrategy(captured.capture());
        var dto = captured.getValue();
        assertEquals("user-a", dto.getUserId());
        assertEquals("org-a", dto.getOrgId());
        assertEquals(request.getIds(), dto.getSelectIds());
        assertSame(request, dto.getSelectRequest());
        assertSame(ReflectionTestUtils.invokeMethod(controller, "getRelatedDataPermission", "customer-a", "ALL",
                permission), dto.getDeptDataPermission());
    }

    @ParameterizedTest
    @ValueSource(strings = { "ALL", "COLLABORATION_VISIBLE" })
    void opportunitySelectionWithoutCustomerContextKeepsItsViewScope(String viewId) throws Exception {
        var exports = mock(OpportunityExportService.class);
        var scope = new DeptDataPermissionDTO();
        String permission = PermissionConstants.OPPORTUNITY_MANAGEMENT_READ;
        if ("ALL".equals(viewId)) {
            when(dataScope.getDeptDataPermission("user-a", "org-a", permission)).thenReturn(scope);
        } else {
            when(dataScope.getDeptDataPermission("user-a", "org-a", viewId, permission)).thenReturn(scope);
        }
        var mvc = MockMvcBuilders.standaloneSetup(opportunityController(exports)).build();
        mvc.perform(post("/opportunity/export-select").contentType(MediaType.APPLICATION_JSON).content("""
                {"viewId":"%s","filters":[{"name":"customerId","operator":"EQUALS","value":"customer-a"}],
                 "ids":["mine"],"fileName":"result","headList":[{"key":"name","title":"名称","columnType":"INPUT"}]}
                """.formatted(viewId)))
                .andExpect(status().isOk());

        var captured = ArgumentCaptor.forClass(ExportDTO.class);
        verify(exports).exportSelectWithMergeStrategy(captured.capture());
        assertSame(scope, captured.getValue().getDeptDataPermission());
        verifyNoInteractions(related, permissions);
    }

    @Test
    void deniedCustomerContextDoesNotCreateAnOpportunityExport() {
        var exports = mock(OpportunityExportService.class);
        var request = new OpportunityExportSelectRequest();
        request.setCustomerId("denied-customer");
        doThrow(new GenericException(CrmHttpResultCode.DATA_PERMISSION_FORBIDDEN_ERROR)).when(permissions)
                .checkResourcePermission(PermissionConstants.CUSTOMER_MANAGEMENT_READ,
                        "denied-customer", FormKey.CUSTOMER.getKey(), "user-a", "org-a");

        assertThrows(GenericException.class, () -> opportunityController(exports).opportunityExportSelect(request));
        verifyNoInteractions(dataScope, related, exports);
    }

    @ParameterizedTest
    @ValueSource(strings = { "null", "\"\"", "\" \"", "\"\u2003\"" })
    void invalidCustomerContextDoesNotCreateAnOpportunityExport(String customerIdJson) throws Exception {
        var exports = mock(OpportunityExportService.class);
        var mvc = MockMvcBuilders.standaloneSetup(opportunityController(exports)).build();
        mvc.perform(post("/opportunity/export-select").contentType(MediaType.APPLICATION_JSON).content("""
                {"customerId":%s,"ids":["mine"],"fileName":"result",
                 "headList":[{"key":"name","title":"名称","columnType":"INPUT"}]}
                """.formatted(customerIdJson)))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(dataScope, related, exports);
    }

    private OpportunityController opportunityController(OpportunityExportService exports) {
        var opportunity = new OpportunityController();
        ReflectionTestUtils.setField(opportunity, "relatedResourcePermissionService", related);
        ReflectionTestUtils.setField(opportunity, "resourcePermissionService", permissions);
        ReflectionTestUtils.setField(opportunity, "dataScopeService", dataScope);
        ReflectionTestUtils.setField(opportunity, "opportunityExportService", exports);
        return opportunity;
    }

    @Test
    void customerPaymentRecordStatisticParsesFiltersAndUsesRelatedPermissionScope() {
        ContractPaymentRecordService paymentRecords = mock(ContractPaymentRecordService.class);
        ReflectionTestUtils.setField(controller, "contractPaymentRecordService", paymentRecords);
        DeptDataPermissionDTO scope = new DeptDataPermissionDTO();
        scope.setSelf(true);
        when(related.getCustomerTabDataPermission("customer-a", "user-a", "org-a")).thenReturn(scope);
        CustomerContractPaymentRecordStatisticRequest request = new CustomerContractPaymentRecordStatisticRequest();
        request.setCustomerId("customer-a");
        request.setKeyword("回款");
        request.setFilters(List.of(filter("recordAmount", "100")));
        CustomerPaymentRecordStatisticResponse response = new CustomerPaymentRecordStatisticResponse();
        when(paymentRecords.sumCustomerPaymentAmount(request, "user-a", "org-a", scope)).thenReturn(response);

        try (MockedStatic<ConditionFilterUtils> conditions = mockStatic(ConditionFilterUtils.class)) {
            conditions.when(() -> ConditionFilterUtils.getValidConditions(any())).thenCallRealMethod();

            assertSame(response, controller.calculateCustomerPaymentRecordStatistic(request));

            conditions.verify(() -> ConditionFilterUtils.parseCondition(request,
                    FormKey.CONTRACT_PAYMENT_RECORD.getKey()));
        }
        assertEquals("ALL", request.getViewId());
        verify(paymentRecords).sumCustomerPaymentAmount(request, "user-a", "org-a", scope);
        verify(permissions).checkPermission(PermissionConstants.CONTRACT_PAYMENT_RECORD_READ);
        verify(dataScope).getDeptDataPermission("user-a", "org-a", "ALL", PermissionConstants.CONTRACT_PAYMENT_RECORD_READ);
    }

    private FilterCondition filter(String name, String value) {
        FilterCondition filter = new FilterCondition();
        filter.setName(name);
        filter.setOperator(FilterCondition.CombineConditionOperator.EQUALS.name());
        filter.setValue(value);
        return filter;
    }
}
