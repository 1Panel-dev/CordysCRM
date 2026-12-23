package cn.cordys.crm.customer.mapper;

import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.dto.condition.BaseCondition;
import cn.cordys.common.dto.condition.CombineSearch;
import cn.cordys.common.dto.condition.FilterDBCondition;
import cn.cordys.common.mapper.CommonMapper;
import cn.cordys.common.statistic.ListStatisticMapper.Column;
import cn.cordys.common.statistic.ListStatisticRequest;
import cn.cordys.common.statistic.ListStatisticRequest.AggregateField;
import cn.cordys.common.statistic.ListStatisticRequest.Method;
import cn.cordys.crm.customer.dto.request.CustomerContactPageRequest;
import cn.cordys.crm.customer.dto.request.CustomerPageRequest;
import cn.cordys.crm.lead.dto.request.LeadPageRequest;
import cn.cordys.crm.lead.mapper.ExtLeadMapper;
import cn.cordys.crm.lead.mapper.ExtLeadPoolMapper;
import cn.cordys.crm.system.dto.request.PoolListStatisticRequest;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PoolAndContactStatisticSqlTest {

    private static final Configuration CONFIG = new Configuration();

    @BeforeAll
    static void loadMappers() {
        CONFIG.addMapper(CommonMapper.class);
        CONFIG.addMapper(ExtCustomerMapper.class);
        CONFIG.addMapper(ExtLeadMapper.class);
        CONFIG.addMapper(ExtCustomerPoolMapper.class);
        CONFIG.addMapper(ExtLeadPoolMapper.class);
        CONFIG.addMapper(ExtCustomerContactMapper.class);
    }

    @ParameterizedTest
    @ValueSource(strings = { "ALL", "CLUE_TRANSITION", "CUSTOMER_TRANSITION", "OPPORTUNITY_TRANSITION" })
    void poolStatisticsMatchPoolPages(String viewId) throws Exception {
        var request = new PoolListStatisticRequest();
        request.setPoolId("pool");
        request.setViewId(viewId);
        var lead = new LeadPageRequest();
        lead.setPoolId(request.getPoolId());
        lead.setViewId(viewId);
        assertScope(ExtLeadMapper.class, ExtLeadPoolMapper.class, lead, request, null, "clue");
    }

    @Test
    void sharedCustomersMatchPoolPage() throws Exception {
        var request = new PoolListStatisticRequest();
        request.setPoolId("pool");
        var page = new CustomerPageRequest();
        page.setPoolId(request.getPoolId());
        assertScope(ExtCustomerMapper.class, ExtCustomerPoolMapper.class, page, request, null, "customer");
    }

    @Test
    void contactsKeepOwnerAndDepartmentRestrictions() throws Exception {
        var scope = new DeptDataPermissionDTO();
        scope.setDeptIds(Set.of("dept"));
        assertScope(ExtCustomerContactMapper.class, ExtCustomerContactMapper.class, new CustomerContactPageRequest(),
                new ListStatisticRequest(), scope, "customer_contact");
        scope.setDeptIds(Set.of());
        scope.setInvisible(true);
        assertScope(ExtCustomerContactMapper.class, ExtCustomerContactMapper.class, new CustomerContactPageRequest(),
                new ListStatisticRequest(), scope, "customer_contact");
    }

    @Test
    void hiddenPoolFieldsAreExcludedFromSavedSelection() {
        var request = new PoolListStatisticRequest();
        var visible = new AggregateField("visible", Set.of(Method.SUM));
        request.setAggregateFields(List.of(new AggregateField("hidden", Set.of(Method.MAX)), visible));
        request.excludeHiddenFields(List.of("hidden"));
        assertEquals(List.of(visible), request.getAggregateFields());
    }

    private void assertScope(Class<?> pageMapper, Class<?> statMapper, BaseCondition page,
            ListStatisticRequest request, DeptDataPermissionDTO scope, String table) throws Exception {
        var filter = new FilterDBCondition();
        filter.setName("custom-filter");
        filter.setCustomField(true);
        filter.setOperator("EQUALS");
        filter.setValue("100");
        var search = new CombineSearch();
        search.setConditions(List.of(filter));
        for (var condition : List.of(page, request)) {
            condition.setKeyword("keyword");
            condition.setFilters(List.of(filter));
            condition.setCombineSearch(search);
            condition.setViewCombineSearch(search);
        }
        var params = new HashMap<String, Object>();
        params.put("orgId", "org");
        params.put("userId", "user");
        params.put("dataPermission", scope);
        params.put("source", false);
        params.put("request", page);
        String list = CONFIG.getMappedStatement(pageMapper.getName() + ".list").getBoundSql(params)
                .getSql().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        params.put("request", request);
        params.put("fields", List.of(new Column("number", null, Set.of(Method.SUM, Method.AVG))));
        String sql = CONFIG.getMappedStatement(statMapper.getName() + ".aggregateList").getBoundSql(params)
                .getSql().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        CCJSqlParserUtil.parse(sql);
        assertTrue(sql.contains(list.substring(list.indexOf("from "), list.lastIndexOf("order by")).trim()));
        assertTrue(sql.contains("from " + table + "_field f") && sql.contains("sum(v0) as v0_sum"));
        assertTrue(sql.contains("filter_0") && sql.contains("combine_0") && sql.contains("viewcombine_0"));
        assertFalse(sql.contains("order by") || sql.contains("ref_sub_id") || sql.contains("row_id"));
        if (request instanceof PoolListStatisticRequest) {
            assertTrue(sql.contains("c.in_shared_pool is true and c.pool_id = ?"));
        }
    }
}
