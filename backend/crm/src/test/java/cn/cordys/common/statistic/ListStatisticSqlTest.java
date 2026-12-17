package cn.cordys.common.statistic;

import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.dto.condition.CombineSearch;
import cn.cordys.common.dto.condition.FilterDBCondition;
import cn.cordys.common.mapper.CommonMapper;
import cn.cordys.common.statistic.ListStatisticMapper.Column;
import cn.cordys.common.statistic.ListStatisticRequest.Method;
import cn.cordys.crm.contract.dto.request.ContractPaymentRecordStatisticRequest;
import cn.cordys.crm.contract.mapper.ExtContractMapper;
import cn.cordys.crm.contract.mapper.ExtContractPaymentRecordMapper;
import cn.cordys.crm.customer.mapper.ExtCustomerMapper;
import cn.cordys.crm.opportunity.dto.request.OpportunitySearchStatisticRequest;
import cn.cordys.crm.opportunity.mapper.ExtOpportunityMapper;
import cn.cordys.crm.opportunity.mapper.ExtOpportunityQuotationMapper;
import cn.cordys.crm.order.mapper.ExtOrderMapper;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.reflection.ParamNameResolver;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ListStatisticSqlTest {

    private static final Configuration CONFIG = new Configuration();

    @BeforeAll
    static void loadMappers() throws Exception {
        for (var mapper : List.of(CommonMapper.class, ExtCustomerMapper.class, ExtOpportunityMapper.class,
                ExtContractMapper.class, ExtContractPaymentRecordMapper.class, ExtOrderMapper.class,
                ExtOpportunityQuotationMapper.class)) {
            String path = mapper.getName().replace('.', '/') + ".xml";
            try (var xml = mapper.getClassLoader().getResourceAsStream(path)) {
                new XMLMapperBuilder(xml, CONFIG, path, CONFIG.getSqlFragments()).parse();
            }
        }
    }

    static Stream<Arguments> lists() {
        var opportunity = new OpportunitySearchStatisticRequest();
        opportunity.setViewId("OPPORTUNITY_SUCCESS");
        var payment = new ContractPaymentRecordStatisticRequest();
        payment.setContractId("contract-id");
        payment.setCustomerId("customer-id");
        return Stream.of(
                Arguments.of(ExtOpportunityMapper.class, opportunity, "opportunity_field", "o.stage = 'SUCCESS'"),
                Arguments.of(ExtOpportunityQuotationMapper.class, new ListStatisticRequest(),
                        "opportunity_quotation_field", "o.name like"),
                Arguments.of(ExtContractMapper.class, new ListStatisticRequest(), "contract_field", "c.name like"),
                Arguments.of(ExtContractPaymentRecordMapper.class, payment, "contract_payment_record_field",
                        "cpr.contract_id = ?"),
                Arguments.of(ExtOrderMapper.class, new ListStatisticRequest(), "sales_order_field", "cc.name like"));
    }

    static Stream<Arguments> amountLists() {
        return Stream.of(
                Arguments.of(ExtOpportunityMapper.class, new OpportunitySearchStatisticRequest(), "o.amount"),
                Arguments.of(ExtContractMapper.class, new ListStatisticRequest(), "ct.amount"),
                Arguments.of(ExtOrderMapper.class, new ListStatisticRequest(), "so.amount"),
                Arguments.of(ExtContractPaymentRecordMapper.class, new ContractPaymentRecordStatisticRequest(),
                        "cpr.record_amount"));
    }

    @ParameterizedTest
    @MethodSource("amountLists")
    void excludesMissingAmountsFromLegacyAverages(Class<?> mapper, ListStatisticRequest request, String amount) {
        var statement = CONFIG.getMappedStatement(mapper.getName() + ".searchStatistic");
        var params = Map.of("request", request, "orgId", "org", "userId", "user",
                "dataPermission", new DeptDataPermissionDTO());
        String sql = statement.getBoundSql(params).getSql().replaceAll("\\s+", " ");
        assertTrue(sql.contains("avg(" + amount + ") as averageAmount"), sql);
    }

    @ParameterizedTest
    @MethodSource("lists")
    void aggregatesOncePerRecordWithListConditions(Class<?> mapper, ListStatisticRequest request,
            String table, String condition) throws Exception {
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
        scope.setSelf(true);
        var fields = List.of(new Column("business-id", mapper == ExtContractPaymentRecordMapper.class
                ? "record_amount" : "amount", Set.of(Method.SUM, Method.AVG)),
                new Column("custom-id", null, Set.of(Method.MAX, Method.MIN)));
        var method = ListStatisticMapper.class.getMethod("aggregateList", ListStatisticRequest.class, String.class,
                String.class, DeptDataPermissionDTO.class, List.class);
        var params = new ParamNameResolver(CONFIG, method)
                .getNamedParams(new Object[] { request, "org", "user", scope, fields });
        var statement = CONFIG.getMappedStatement(mapper.getName() + ".aggregateList");
        var bound = statement.getBoundSql(params);
        CCJSqlParserUtil.parse(bound.getSql());
        String sql = bound.getSql().replaceAll("\\s+", " ");
        String owner = mapper == ExtOpportunityQuotationMapper.class ? "oq.create_user" : ".owner";
        assertTrue(sql.contains("SELECT DISTINCT") && sql.contains(owner + " = ?"));
        assertTrue(sql.contains(condition) && sql.contains("FROM " + table + " f"));
        assertTrue(sql.contains("filter_0") && sql.contains("combine_0") && sql.contains("viewCombine_0"));
        assertTrue(sql.contains("AVG(amount) AS averageAmount"));
        assertTrue(sql.contains("SUM(v0) AS v0_SUM") && sql.contains("AVG(v0) AS v0_AVG"));
        assertTrue(sql.contains("MAX(v1) AS v1_MAX") && sql.contains("MIN(v1) AS v1_MIN"));
        assertFalse(sql.contains("custom-id") || sql.contains("order by") || sql.contains("limit"));
        scope.setInvisible(true);
        assertTrue(statement.getBoundSql(params).getSql().contains("AND 0"));
    }
}
