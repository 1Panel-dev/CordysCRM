package cn.cordys.crm.analytics.service;

import cn.cordys.common.constants.InternalUser;
import cn.cordys.common.constants.InternalUserView;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.permission.PermissionUtils;
import cn.cordys.common.service.DataScopeService;
import cn.cordys.crm.analytics.dto.request.AnalyticsQueryRequest;
import cn.cordys.crm.analytics.dto.request.AnalyticsQueryRequest.Aggregate;
import cn.cordys.crm.analytics.dto.request.AnalyticsQueryRequest.View;
import cn.cordys.crm.customer.service.PoolCustomerService;
import cn.cordys.crm.form.mapper.ExtCustomFormDataMapper;
import cn.cordys.crm.form.service.CustomFormAnalyticsAccessService;
import cn.cordys.crm.lead.service.PoolLeadService;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.scripting.defaults.DefaultParameterHandler;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

import java.sql.PreparedStatement;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static cn.cordys.crm.analytics.service.AnalyticsServiceTest.metric;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 真实列表 XML + 授权入口：捕捉绑定别名、视图、空权限和池/自定义表单授权回归。 */
class AnalyticsAccessServiceTest {
    private final AnalyticsAccessService service = new AnalyticsAccessService();
    private final DataScopeService scopes = mock(DataScopeService.class);
    private final CustomFormAnalyticsAccessService forms = mock(CustomFormAnalyticsAccessService.class);
    private final PoolCustomerService customerPools = mock(PoolCustomerService.class);
    private final PoolLeadService leadPools = mock(PoolLeadService.class);

    @BeforeEach
    void setup() throws Exception {
        SqlSessionFactory factory = mock(SqlSessionFactory.class);
        when(factory.getConfiguration()).thenReturn(configuration());
        ReflectionTestUtils.setField(service, "sqlSessionFactory", factory);
        ReflectionTestUtils.setField(service, "dataScopeService", scopes);
        ReflectionTestUtils.setField(service, "customFormAccess", forms);
        ReflectionTestUtils.setField(service, "poolCustomerService", customerPools);
        ReflectionTestUtils.setField(service, "poolLeadService", leadPools);
        when(scopes.getDeptDataPermission(anyString(), anyString(), anyString(), anyString()))
                .thenAnswer(invocation -> {
                    var scope = new DeptDataPermissionDTO();
                    String view = invocation.getArgument(2);
                    scope.setViewId(view);
                    scope.setAll(view.equals("ALL"));
                    scope.setSelf(view.equals("SELF"));
                    scope.setVisible(InternalUserView.isVisible(view, invocation.getArgument(3)));
                    if (view.equals("DEPARTMENT")) {
                        scope.getDeptIds().add("dept-a");
                    }
                    return scope;
                });
    }

    static Configuration configuration() throws Exception {
        Configuration configuration = new Configuration();
        parse(configuration, "cn/cordys/common/mapper/CommonMapper.xml");
        for (var source : AnalyticsAccessService.SOURCES.values()) {
            parse(configuration,
                    source.statementId().substring(0, source.statementId().lastIndexOf('.')).replace('.', '/')
                            + ".xml");
        }
        parse(configuration, ExtCustomFormDataMapper.class.getName().replace('.', '/') + ".xml");
        return configuration;
    }

    private static void parse(Configuration configuration, String resource) throws Exception {
        try (var input = AnalyticsAccessServiceTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(input, resource);
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
    }

    static Stream<String> modules() {
        return AnalyticsAccessService.SOURCES.keySet().stream().sorted();
    }

    @ParameterizedTest
    @MethodSource("modules")
    void everyModuleRendersAndBindsItsOriginalList(String formKey) throws Exception {
        try (var permission = permitted()) {
            for (View view : View.values()) {
                if (view == View.VISIBLE && !formKey.equals("customer")) {
                    continue;
                }
                if ((formKey.equals("product") || formKey.equals("price")) && view != View.ALL) {
                    continue;
                }
                var access = service.resolve(formKey, view, null, "viewer", "org-a");
                assertFalse(access.empty());
                assertTrue(access.boundSql().getParameterMappings().stream()
                        .noneMatch(mapping -> "request.keyword".equals(mapping.getProperty())));
                assertFalse(access.boundSql().getSql().contains("${"));
                assertFalse(access.boundSql().getSql().toLowerCase().contains(" limit "));
                PreparedStatement statement = mock(PreparedStatement.class);
                new DefaultParameterHandler(access.statement(), access.boundSql().getParameterObject(),
                        access.boundSql()).setParameters(statement);
                verify(statement, atLeastOnce()).setString(anyInt(), eq("org-a"));
                // 从实体发现字段存储能力应覆盖全部模块，不允许首次请求时才发现缺类。
                assertDoesNotThrow(access.source()::hasSubtableFields);
            }
        }
    }

    @ParameterizedTest
    @CsvSource({
            "customer, c.name,",
            "contact, cc.name, cc.phone",
            "clue, c.name, c.phone",
            "opportunity, o.name, c.name",
            "contract, ct.name, c.name",
            "record, c.name, cu.name",
            "plan, c.name, cu.name"
    })
    void keywordBindsOnlyToTheOriginalListColumns(String form, String first, String second) throws Exception {
        try (var permission = permitted()) {
            String keyword = "华东 O'Reilly";
            var access = service.resolve(form, View.SELF, null, keyword, "viewer", "org-a");
            var bound = access.boundSql();
            String sql = bound.getSql();
            assertFalse(sql.contains(keyword));
            assertTrue(sql.contains(first + " like concat("));
            if (second != null) {
                assertTrue(sql.contains(second + " like concat("));
            }
            var statement = mock(PreparedStatement.class);
            new DefaultParameterHandler(access.statement(), bound.getParameterObject(), bound).setParameters(statement);
            verify(statement, times(second == null ? 1 : 2)).setString(anyInt(), eq(keyword));
            verify(statement, atLeastOnce()).setString(anyInt(), eq("org-a"));
            verify(statement, atLeastOnce()).setString(anyInt(), eq("viewer"));
        }
    }

    @Test
    void recordAnalyticsUsesNarrowProjectionAndKeepsScopedListConditions() {
        try (var permission = permitted()) {
            var all = service.resolve("record", View.ALL, null, "viewer", "org-a");
            String sql = all.boundSql().getSql().replaceAll("\\s+", " ").trim();
            assertTrue(sql.startsWith("SELECT fur.id, fur.organization_id, fur.type, fur.follow_time "
                    + "FROM follow_up_record fur"));
            assertEquals(Boolean.TRUE, all.boundSql().getAdditionalParameter("useTransitionSubquery"));
            assertTrue(sql.contains("fur.organization_id = ?"));
            assertTrue(sql.contains("NOT EXISTS"));
            assertTrue(sql.contains("c.id = fur.clue_id AND c.transition_type = 'CUSTOMER'"));
            assertFalse(sql.contains("JOIN customer"));
            assertFalse(sql.contains("ORDER BY"));

            var own = service.resolve("record", View.SELF, null, "viewer", "org-a");
            assertTrue(own.boundSql().getSql().contains("fur.owner = ?"));
            assertEquals(Boolean.FALSE, own.boundSql().getAdditionalParameter("useTransitionSubquery"));
            var department = service.resolve("record", View.DEPARTMENT, null, "viewer", "org-a");
            assertTrue(department.boundSql().getSql().contains("souu.department_id IN"));
            assertEquals(Boolean.FALSE, department.boundSql().getAdditionalParameter("useTransitionSubquery"));
            var keyword = service.resolve("record", View.ALL, null, "华东", "viewer", "org-a");
            assertTrue(keyword.boundSql().getSql().contains("LEFT JOIN customer cu"));
            assertTrue(keyword.boundSql().getSql().contains("cu.name like concat("));
            assertEquals(Boolean.FALSE, keyword.boundSql().getAdditionalParameter("useTransitionSubquery"));
            var plan = service.resolve("plan", View.ALL, null, "viewer", "org-a");
            assertTrue(plan.statement().getId().endsWith(".selectTotalList"));
        }
    }

    @Test
    void recordCountReusesUniqueVisibleRowsAndKeepsRestrictedScopes() {
        try (var permission = permitted()) {
            var request = new AnalyticsQueryRequest();
            request.setFormKey("record");
            request.setMetrics(List.of(metric(Aggregate.COUNT, null, "total")));
            var catalog = AnalyticsSchemaService.catalog("record", List.of(), Map.of());
            var all = service.resolve("record", View.ALL, null, "viewer", "org-a");
            var plan = AnalyticsSqlBuilder.compile(all, catalog, request);
            String sql = plan.sql();
            assertTrue(sql.contains("from analytics_visible a where a.organization_id = ?"));
            assertTrue(sql.contains("NOT EXISTS"));
            assertEquals(List.of("org-a", request.getLimit()), plan.parameters());
            assertFalse(sql.contains("select distinct analytics_filtered.*"));
            assertFalse(sql.contains("count(distinct id) from analytics_filtered"));
            assertFalse(sql.contains("as _invalid_total from analytics_bucketed"));

            for (View view : List.of(View.SELF, View.DEPARTMENT, View.ALL)) {
                request.setView(view);
                request.setKeyword(view == View.ALL ? "华东" : null);
                var access = service.resolve("record", view, null, request.getKeyword(), "viewer", "org-a");
                var scoped = AnalyticsSqlBuilder.compile(access, catalog, request);
                assertTrue(scoped.sql().contains(access.boundSql().getSql()));
                assertTrue(scoped.sql().contains("a.id in (select id from analytics_visible)"));
            }
        }
    }

    @Test
    void keywordCannotSilentlyExpandToOtherListsOrPools() {
        try (var permission = permitted()) {
            for (String form : List.of("quotation", "invoice", "contractPaymentPlan", "contractPaymentRecord",
                    "order", "product", "price", "custom-a")) {
                assertThrows(GenericException.class,
                        () -> service.resolve(form, View.ALL, null, "华东", "viewer", "org-a"), form);
            }
            for (String form : List.of("clue", "customer")) {
                assertThrows(GenericException.class,
                        () -> service.resolve(form, View.ALL, "pool-a", "华东", "viewer", "org-a"), form);
            }
            verifyNoInteractions(forms, scopes, customerPools, leadPools);
        }
    }

    @Test
    void visibleCustomersUseCollaborationListEvenWithOrganizationPermission() {
        ReflectionTestUtils.setField(service, "dataScopeService", new DataScopeService());
        String viewer = InternalUser.ADMIN.getValue();
        try (var permission = permitted()) {
            var visible = service.resolve("customer", View.VISIBLE, null, viewer, "org-a");
            assertEquals("VISIBLE", visible.scope().view());
            assertEquals("COLLABORATION", visible.scope().effectiveScope());
            String sql = visible.boundSql().getSql();
            assertTrue(sql.contains("join customer_collaboration cc on c.id = cc.customer_id"));
            assertTrue(sql.contains("cc.user_id = ?"));
            assertTrue(sql.contains("c.owner != ?"));
            assertTrue(sql.contains("c.in_shared_pool is false"));
            assertTrue(sql.contains("c.organization_id = ?"));

            var all = service.resolve("customer", View.ALL, null, viewer, "org-a");
            assertEquals("ORGANIZATION", all.scope().effectiveScope());
            assertFalse(all.boundSql().getSql().contains("join customer_collaboration"));
        }
    }

    @Test
    void leadAnalyticsUsesExistingFormAndStorage() {
        var source = AnalyticsAccessService.SOURCES.get("clue");
        assertNotNull(source);
        assertEquals("clue", source.table());
        assertFalse(source.hasSubtableFields());
    }

    @Test
    void deniesModuleAccessBeforeRenderingAnySql() {
        try (var permission = mockStatic(PermissionUtils.class)) {
            assertThrows(GenericException.class, () -> service.resolve("customer", View.ALL, null, "viewer", "org-a"));
            assertThrows(GenericException.class,
                    () -> service.resolve("customer", View.VISIBLE, null, "viewer", "org-a"));
            assertThrows(GenericException.class,
                    () -> service.resolve("customer", View.ALL, null, "华东", "viewer", "org-a"));
            verifyNoInteractions(scopes);
        }
    }

    @Test
    void emptyPermissionCannotBecomeUnrestrictedCustomerQuery() {
        when(scopes.getDeptDataPermission(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(new DeptDataPermissionDTO());
        try (var permission = permitted()) {
            assertTrue(service.resolve("customer", View.ALL, null, "viewer", "org-a").empty());
            assertTrue(service.resolve("record", View.ALL, null, "viewer", "org-a").empty());
        }
    }

    @Test
    void poolPermissionAndMembershipAreBothRequired() {
        try (var permission = mockStatic(PermissionUtils.class)) {
            permission.when(() -> PermissionUtils.hasPermission(PermissionConstants.CUSTOMER_MANAGEMENT_READ))
                    .thenReturn(true);
            assertThrows(GenericException.class,
                    () -> service.resolve("customer", View.ALL, "pool-a", "viewer", "org-a"));
            verifyNoInteractions(customerPools);
            permission.when(() -> PermissionUtils.hasPermission(PermissionConstants.CUSTOMER_MANAGEMENT_POOL_READ))
                    .thenReturn(true);
            service.resolve("customer", View.ALL, "pool-a", "viewer", "org-a");
            verify(customerPools).checkPoolMember("pool-a", "viewer", "org-a");
            doThrow(new GenericException("denied")).when(customerPools).checkPoolMember("foreign-pool", "viewer",
                    "org-a");
            assertThrows(GenericException.class,
                    () -> service.resolve("customer", View.ALL, "foreign-pool", "viewer", "org-a"));
        }
    }

    @Test
    void customFormRoleCannotBeWidenedByAllView() {
        when(forms.manageOwn("custom-a", "viewer", "org-a")).thenReturn(true);
        try (var permission = permitted()) {
            var own = service.resolve("custom-a", View.ALL, null, "viewer", "org-a");
            assertEquals("SELF", own.scope().effectiveScope());
            assertTrue(own.boundSql().getSql().contains("d.owner = ?"));
            assertTrue(own.boundSql().getSql().contains("custom_form_id = ?"));
            verify(forms).manageOwn("custom-a", "viewer", "org-a");
            doThrow(new GenericException("denied")).when(forms).manageOwn("foreign-form", "viewer", "org-a");
            assertThrows(GenericException.class,
                    () -> service.resolve("foreign-form", View.ALL, null, "viewer", "org-a"));
        }
    }

    @Test
    void rejectsUnsupportedScopesInsteadOfIgnoringThem() {
        try (var permission = permitted()) {
            assertThrows(GenericException.class,
                    () -> service.resolve("contract", View.VISIBLE, null, "viewer", "org-a"));
            assertThrows(GenericException.class,
                    () -> service.resolve("customer", View.SELF, "pool-a", "viewer", "org-a"));
            assertThrows(GenericException.class,
                    () -> service.resolve("customer", View.VISIBLE, "pool-a", "viewer", "org-a"));
            assertThrows(GenericException.class,
                    () -> service.resolve("custom-a", View.DEPARTMENT, null, "viewer", "org-a"));
            assertThrows(GenericException.class, () -> service.resolve("product", View.SELF, null, "viewer", "org-a"));
        }
    }

    static MockedStatic<PermissionUtils> permitted() {
        var permission = mockStatic(PermissionUtils.class);
        permission.when(() -> PermissionUtils.hasPermission(anyString())).thenReturn(true);
        return permission;
    }
}
