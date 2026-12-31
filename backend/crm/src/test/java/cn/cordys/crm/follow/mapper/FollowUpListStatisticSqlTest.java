package cn.cordys.crm.follow.mapper;

import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.dto.condition.CombineSearch;
import cn.cordys.common.dto.condition.FilterDBCondition;
import cn.cordys.common.mapper.CommonMapper;
import cn.cordys.common.statistic.ListStatisticMapper;
import cn.cordys.common.statistic.ListStatisticMapper.Column;
import cn.cordys.common.statistic.ListStatisticRequest;
import cn.cordys.common.statistic.ListStatisticRequest.Method;
import cn.cordys.crm.customer.mapper.ExtCustomerMapper;
import cn.cordys.crm.follow.dto.request.FollowUpPlanPageRequest;
import cn.cordys.crm.follow.dto.request.PlanHomeStatisticRequest;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.reflection.ParamNameResolver;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FollowUpListStatisticSqlTest {

    private static final Configuration CONFIG = new Configuration();

    @BeforeAll
    static void loadMappers() throws Exception {
        for (var mapper : List.of(CommonMapper.class, ExtCustomerMapper.class, ExtFollowUpRecordMapper.class,
                ExtFollowUpPlanMapper.class)) {
            String path = mapper.getName().replace('.', '/') + ".xml";
            try (var xml = mapper.getClassLoader().getResourceAsStream(path)) {
                new XMLMapperBuilder(xml, CONFIG, path, CONFIG.getSqlFragments()).parse();
            }
        }
    }

    @ParameterizedTest
    @CsvSource({
            "restoreCustomerIfLatest, customer, customer_id, customerId",
            "restoreOpportunityIfLatest, opportunity, opportunity_id, opportunityId",
            "restoreLeadIfLatest, clue, clue_id, clueId"
    })
    void latestUpdateKeepsUndatedOwnersAndGuardsBothOriginalValues(String method, String table, String column,
            String field) {
        var statement = CONFIG.getMappedStatement(ExtFollowUpRecordMapper.class.getName() + "." + method);
        var bound = statement.getBoundSql(Map.of("old", Map.of()));
        String sql = bound.getSql().replaceAll("\\s+", " ");
        assertTrue(sql.contains("UPDATE " + table + " p LEFT JOIN"));
        assertTrue(sql.contains("organization_id = ? AND type = ? AND " + column + " = ?"));
        assertTrue(sql.contains("ORDER BY follow_time DESC, create_time DESC, id ASC LIMIT 1"));
        assertTrue(sql.contains("SET p.follow_time = latest.follow_time, p.follower = latest.owner"));
        assertTrue(sql.contains("p.id = ? AND p.organization_id = ? AND p.follow_time <=> ? AND p.follower <=> ?"));
        assertEquals(List.of("old.organizationId", "old.type", "old." + field, "old." + field, "old.organizationId",
                "old.followTime", "old.owner"), bound.getParameterMappings().stream().map(p -> p.getProperty()).toList());
    }

    @Test
    void recordsAggregateWithoutPageOrSortAndRespectScope() throws Exception {
        var request = new ListStatisticRequest();
        var scope = new DeptDataPermissionDTO();
        scope.setSelf(true);
        String sql = aggregateSql(ExtFollowUpRecordMapper.class, request, scope);
        assertTrue(sql.contains("FROM follow_up_record_field f") && sql.contains("fur.owner = ?"));
        assertTrue(sql.contains("c.transition_type != 'CUSTOMER'"));
        scope.setSelf(false);
        scope.setInvisible(true);
        assertTrue(aggregateSql(ExtFollowUpRecordMapper.class, request, scope).contains("AND 0"));
    }

    @Test
    void plansRespectStatusKeywordFiltersAndDepartment() throws Exception {
        var request = new PlanHomeStatisticRequest();
        request.setStatus("PREPARED");
        request.setKeyword("keyword");
        var filter = new FilterDBCondition();
        filter.setName("custom-filter");
        filter.setCustomField(true);
        filter.setOperator("EQUALS");
        filter.setValue("100");
        request.setFilters(List.of(filter));
        var search = new CombineSearch();
        search.setConditions(List.of(filter));
        request.setCombineSearch(search);
        request.setViewCombineSearch(search);
        var scope = new DeptDataPermissionDTO();
        scope.setDeptIds(Set.of("department"));
        String sql = aggregateSql(ExtFollowUpPlanMapper.class, request, scope);
        assertTrue(sql.contains("FROM follow_up_plan_field f") && sql.contains("fup.status = ?"));
        assertTrue(sql.contains("souu.department_id IN"));
        assertTrue(sql.contains("cu.name like") && sql.contains("c.name like"));
        assertTrue(sql.contains("filter_0") && sql.contains("combine_0") && sql.contains("viewCombine_0"));
        request.setStatus("ALL");
        assertFalse(aggregateSql(ExtFollowUpPlanMapper.class, request, scope).contains("fup.status = ?"));
    }

    @ParameterizedTest
    @ValueSource(strings = { "CLUE", "CUSTOMER", "OPPORTUNITY", "CUSTOMER,OPPORTUNITY", "CUSTOMER,CLUE",
            "OPPORTUNITY,CLUE", "CUSTOMER,OPPORTUNITY,CLUE" })
    void personalPlanCountsUseTheListScopeWithoutPaginationOrDetailJoins(String modules) throws Exception {
        var request = new FollowUpPlanPageRequest();
        request.setMyPlan(true);
        request.setStatus("PREPARED");
        var types = List.of(modules.split(","));
        var mapper = ExtFollowUpPlanMapper.class;
        var statisticMethod = mapper.getMethod("selectPersonalPlanStatistic", FollowUpPlanPageRequest.class,
                String.class, String.class, List.class, long.class, long.class, long.class);
        var args = new ParamNameResolver(CONFIG, statisticMethod)
                .getNamedParams(new Object[] { request, "user", "org", types, 100L, 200L, 50L });
        var bound = CONFIG.getMappedStatement(mapper.getName() + ".selectPersonalPlanStatistic").getBoundSql(args);
        CCJSqlParserUtil.parse(bound.getSql());
        String sql = bound.getSql().replaceAll("\\s+", " ").trim();
        assertTrue(sql.contains("COUNT(*) AS total") && sql.contains("COUNT(fup.estimated_time) AS scanned"));
        assertTrue(sql.contains("COUNT(CASE WHEN fup.estimated_time >= ? AND fup.estimated_time < ? THEN 1 END) AS today"));
        assertTrue(sql.contains("COUNT(CASE WHEN fup.estimated_time < ? THEN 1 END) AS overdue48h"));
        assertFalse(sql.contains("ORDER BY") || sql.contains("LIMIT") || sql.contains("JOIN customer"));
        assertEquals(List.of("todayStart", "tomorrowStart", "overdueBefore", "orgId", "userId", "request.status"),
                bound.getParameterMappings().stream().limit(6).map(p -> p.getProperty()).toList());

        var listMethod = mapper.getMethod("selectList", FollowUpPlanPageRequest.class, String.class, String.class,
                String.class, String.class, List.class);
        var listArgs = new ParamNameResolver(CONFIG, listMethod)
                .getNamedParams(new Object[] { request, "user", "org", null, null, types });
        String list = CONFIG.getMappedStatement(mapper.getName() + ".selectList").getBoundSql(listArgs)
                .getSql().replaceAll("\\s+", " ").trim();
        assertEquals(list.substring(list.indexOf("LEFT JOIN clue"), list.indexOf(" ORDER BY")),
                sql.substring(sql.indexOf("LEFT JOIN clue")));
        assertTrue(sql.contains("fup.organization_id = ?") && sql.contains("c.transition_type != 'CUSTOMER'"));
        assertTrue(sql.contains("fup.owner = ? AND fup.status = ?"));
        assertEquals(types.contains("CLUE"), sql.contains("fup.clue_id is not null"));
        assertEquals(types.contains("CUSTOMER"), sql.contains("fup.customer_id is not null"));
        assertEquals(types.contains("OPPORTUNITY"), sql.contains("fup.opportunity_id is not null"));
        assertEquals(types.contains("OPPORTUNITY"), sql.substring(sql.indexOf("fup.type in")).contains("'CUSTOMER'"));
    }

    private String aggregateSql(Class<? extends ListStatisticMapper> mapper, ListStatisticRequest request,
            DeptDataPermissionDTO scope) throws Exception {
        var fields = List.of(new Column("custom-id", null, Set.of(Method.SUM, Method.AVG, Method.MAX, Method.MIN)));
        var method = mapper.getMethod("aggregateList", ListStatisticRequest.class, String.class, String.class,
                DeptDataPermissionDTO.class, List.class);
        var params = new ParamNameResolver(CONFIG, method)
                .getNamedParams(new Object[] { request, "org", "user", scope, fields });
        var bound = CONFIG.getMappedStatement(mapper.getName() + ".aggregateList").getBoundSql(params);
        CCJSqlParserUtil.parse(bound.getSql());
        String sql = bound.getSql().replaceAll("\\s+", " ");
        assertTrue(sql.contains("SELECT DISTINCT") && sql.contains(".organization_id = ?"));
        for (Method aggregate : fields.getFirst().methods()) {
            assertTrue(sql.contains(aggregate.name() + "(v0) AS v0_" + aggregate.name()));
        }
        assertFalse(sql.contains("ref_sub_id") || sql.contains("row_id") || sql.contains(".amount"));
        assertFalse(sql.contains("sort_table") || sql.contains("ORDER BY") || sql.contains("LIMIT"));
        return sql;
    }
}
