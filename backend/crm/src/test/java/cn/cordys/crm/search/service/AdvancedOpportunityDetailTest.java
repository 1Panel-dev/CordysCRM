package cn.cordys.crm.search.service;

import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.mapper.CommonMapper;
import cn.cordys.common.service.DataScopeService;
import cn.cordys.crm.customer.mapper.ExtCustomerMapper;
import cn.cordys.crm.opportunity.mapper.ExtOpportunityMapper;
import cn.cordys.crm.product.domain.Product;
import cn.cordys.crm.product.mapper.ExtProductMapper;
import cn.cordys.crm.search.response.advanced.OpportunityRepeatResponse;
import cn.cordys.crm.search.service.advanced.AdvancedCustomerSearchService;
import cn.cordys.crm.system.dto.request.RepeatCustomerDetailPageRequest;
import com.github.pagehelper.PageHelper;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AdvancedOpportunityDetailTest {
    private static final Configuration CONFIG = new Configuration();

    @BeforeAll
    static void loadQueries() {
        CONFIG.addMapper(CommonMapper.class);
        CONFIG.addMapper(ExtCustomerMapper.class);
        CONFIG.addMapper(ExtOpportunityMapper.class);
        CONFIG.addMapper(ExtProductMapper.class);
    }

    @Test
    void permissionLookupPrecedesPagingAndProductsUseTheCurrentOrganization() {
        var service = new AdvancedCustomerSearchService();
        var permissions = mock(DataScopeService.class);
        var opportunities = mock(ExtOpportunityMapper.class);
        var products = mock(ExtProductMapper.class);
        ReflectionTestUtils.setField(service, "dataScopeService", permissions);
        ReflectionTestUtils.setField(service, "extOpportunityMapper", opportunities);
        ReflectionTestUtils.setField(service, "extProductMapper", products);
        var scope = new DeptDataPermissionDTO();
        scope.setSelf(true);
        when(permissions.getDeptDataPermission("user", "org", PermissionConstants.OPPORTUNITY_MANAGEMENT_READ))
                .thenAnswer(invocation -> {
                    assertNull(PageHelper.getLocalPage());
                    return scope;
                });
        var record = new OpportunityRepeatResponse();
        record.setProducts(List.of("product", "foreign"));
        when(opportunities.getRepeatList("customer", "org", "user", scope))
                .thenReturn(List.of(record, new OpportunityRepeatResponse()));
        var product = new Product();
        product.setId("product");
        product.setName("产品");
        when(products.listIdNameByIds(List.of("product", "foreign"), "org")).thenReturn(List.of(product));
        var request = new RepeatCustomerDetailPageRequest();
        request.setId("customer");
        request.setCurrent(2);
        request.setPageSize(10);
        try {
            var page = service.getRepeatOpportunityDetail(request, "org", "user");
            assertEquals(2, page.getCurrent());
            assertEquals(10, page.getPageSize());
            assertEquals(List.of("产品"), page.getList().getFirst().getProductNames());
            assertTrue(page.getList().getLast().getProductNames().isEmpty());
        } finally {
            PageHelper.clearPage();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "getRepeatList", "getRepeatCountMap" })
    void detailAndCountsRespectBothOrganizationsAndOpportunityReadScope(String query) throws Exception {
        var statement = CONFIG.getMappedStatement(ExtOpportunityMapper.class.getName() + "." + query);
        DeptDataPermissionDTO scope = new DeptDataPermissionDTO();
        Map<String, Object> params = Map.of("customerId", "customer", "customerIds", List.of("customer"),
                "orgId", "org", "userId", "user", "dataPermission", scope);
        assertTrue(statement.getBoundSql(params).getSql().contains("and 0"));

        scope.setSelf(true);
        String self = statement.getBoundSql(params).getSql().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        CCJSqlParserUtil.parse(self);
        assertTrue(self.contains("o.organization_id = ?"));
        assertTrue(self.contains("c.organization_id = ?"));
        assertTrue(self.contains("c.in_shared_pool is false"));
        assertTrue(self.contains("o.owner = ?"));
        assertTrue(self.contains(query.equals("getRepeatList") ? "o.customer_id = ?" : "o.customer_id in"));

        scope.setSelf(false);
        scope.setDeptIds(Set.of("dept"));
        String dept = statement.getBoundSql(params).getSql().replaceAll("\\s+", " ");
        CCJSqlParserUtil.parse(dept);
        assertTrue(dept.contains("scope_user.organization_id = ?"));
        assertTrue(dept.contains("scope_user.user_id = o.owner"));
        assertTrue(dept.contains("scope_user.department_id in"));

        scope.setDeptIds(Set.of());
        scope.setAll(true);
        String all = statement.getBoundSql(params).getSql().replaceAll("\\s+", " ");
        assertTrue(all.contains("o.organization_id = ?"));
        assertFalse(all.contains("o.owner = ?"));
        scope.setInvisible(true);
        assertTrue(statement.getBoundSql(params).getSql().contains("and 0"));
    }

    @Test
    void productNamesMustBelongToCurrentOrganization() {
        String sql = CONFIG.getMappedStatement(ExtProductMapper.class.getName() + ".listIdNameByIds")
                .getBoundSql(Map.of("ids", List.of("product"), "orgId", "org")).getSql();
        assertTrue(sql.contains("organization_id = ? and id in"));
    }
}
