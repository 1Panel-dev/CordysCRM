package cn.cordys.crm.contract.mapper;

import cn.cordys.common.constants.FormKey;
import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.dto.condition.CombineSearch;
import cn.cordys.common.dto.condition.FilterDBCondition;
import cn.cordys.common.mapper.CommonMapper;
import cn.cordys.common.statistic.ListStatisticMapper;
import cn.cordys.common.statistic.ListStatisticMapper.Column;
import cn.cordys.common.statistic.ListStatisticRequest;
import cn.cordys.common.statistic.ListStatisticRequest.AggregateField;
import cn.cordys.common.statistic.ListStatisticRequest.Method;
import cn.cordys.common.statistic.ListStatisticService;
import cn.cordys.crm.customer.mapper.ExtCustomerMapper;
import cn.cordys.crm.system.dto.field.InputNumberField;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ContractListStatisticSqlTest {

    @Test
    void paymentPlansAggregateFieldsWithinTheDepartmentScope() throws Exception {
        var scope = new DeptDataPermissionDTO();
        scope.setDeptIds(Set.of("department"));
        scope.setViewId("DEPARTMENT");
        var fields = List.of(new Column("plan-amount", null, Set.of(Method.SUM, Method.AVG)));
        assertColumnMapping(FormKey.CONTRACT_PAYMENT_PLAN, fields,
                numberField("plan-amount", "contractPaymentPlanPlanAmount"));
        String sql = aggregateSql(ExtContractPaymentPlanMapper.class, scope, fields);
        assertTrue(sql.contains("from contract_payment_plan_field f") && sql.contains("f.resource_id = cpp.id"));
        assertTrue(sql.contains("sum(v0) as v0_sum") && sql.contains("avg(v0) as v0_avg"));
        assertTrue(sql.contains("sou.department_id in") && sql.contains("cpp.name like"));
        assertFalse(sql.contains("cpp.amount") || sql.contains("cpp.plan_amount"));
    }

    @Test
    void invoicesAggregateBusinessAndCustomFieldsWithinTheListScope() throws Exception {
        var scope = new DeptDataPermissionDTO();
        scope.setSelf(true);
        var fields = List.of(new Column("amount", "amount", Set.of(Method.SUM)),
                new Column("taxRate", "tax_rate", Set.of(Method.AVG)),
                new Column("quantity-id", null, Set.of(Method.MIN, Method.MAX)));
        assertColumnMapping(FormKey.INVOICE, fields, numberField("amount-id", "invoiceAmount"),
                numberField("tax-id", "invoiceTaxRate"), numberField("quantity-id", "invoiceQuantity"));
        String sql = aggregateSql(ExtContractInvoiceMapper.class, scope, fields);
        assertTrue(sql.contains("ci.amount as v0") && sql.contains("ci.tax_rate as v1"));
        assertTrue(sql.contains("from contract_invoice_field f") && sql.contains("f.resource_id = ci.id"));
        assertTrue(sql.contains("min(v2) as v2_min") && sql.contains("max(v2) as v2_max"));
        assertTrue(sql.contains("ci.owner = ?") && sql.contains("ci.name like"));
        scope.setSelf(false);
        scope.setInvisible(true);
        assertTrue(aggregateSql(ExtContractInvoiceMapper.class, scope, fields).contains("and 0"));
    }

    private InputNumberField numberField(String id, String internalKey) {
        var field = new InputNumberField();
        field.setId(id);
        field.setInternalKey(internalKey);
        field.setReadable(true);
        return field;
    }

    private void assertColumnMapping(FormKey form, List<Column> expected, BaseField... fields) {
        var config = new ModuleFormConfigDTO();
        config.setFields(List.of(fields));
        var cache = mock(ModuleFormCacheService.class);
        when(cache.getConfig(form.getKey(), "org")).thenReturn(config);
        var request = new ListStatisticRequest();
        request.setAggregateFields(expected.stream().map(c -> new AggregateField(c.fieldId(), c.methods())).toList());
        new ListStatisticService(cache).query(form, request, "user", "org", new DeptDataPermissionDTO(),
                (query, org, user, scope, columns) -> {
                    assertEquals(expected, columns);
                    return Map.of();
                });
    }

    private String aggregateSql(Class<? extends ListStatisticMapper> mapper, DeptDataPermissionDTO scope,
            List<Column> fields) throws Exception {
        var configuration = new Configuration();
        configuration.addMapper(CommonMapper.class);
        configuration.addMapper(ExtCustomerMapper.class);
        configuration.addMapper(mapper);
        var request = new ListStatisticRequest();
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
        var statement = configuration.getMappedStatement(mapper.getName() + ".aggregateList");
        var bound = statement.getBoundSql(Map.of("request", request, "orgId", "org", "userId", "user",
                "dataPermission", scope, "fields", fields));
        CCJSqlParserUtil.parse(bound.getSql());
        String sql = bound.getSql().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        assertTrue(sql.contains("select distinct") && sql.contains(".organization_id = ?"));
        assertTrue(sql.contains("f.ref_sub_id is null") && sql.contains("f.row_id is null"));
        assertTrue(sql.contains("filter_0") && sql.contains("combine_0") && sql.contains("viewcombine_0"));
        assertFalse(sql.contains("order by") || sql.contains("limit") || sql.contains("sort_table"));
        return sql;
    }
}
