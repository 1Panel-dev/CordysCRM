package cn.cordys.crm.product.mapper;

import cn.cordys.common.constants.FormKey;
import cn.cordys.common.dto.condition.CombineSearch;
import cn.cordys.common.dto.condition.FilterDBCondition;
import cn.cordys.common.mapper.CommonMapper;
import cn.cordys.common.statistic.ListStatisticMapper.Column;
import cn.cordys.common.statistic.ListStatisticRequest;
import cn.cordys.common.statistic.ListStatisticRequest.AggregateField;
import cn.cordys.common.statistic.ListStatisticRequest.Method;
import cn.cordys.common.statistic.ListStatisticService;
import cn.cordys.crm.product.dto.request.ProductStatisticRequest;
import cn.cordys.crm.system.dto.field.InputNumberField;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ProductListStatisticTest {

    @Test
    void resolvesProductPriceBusinessKey() {
        var field = new InputNumberField();
        field.setId("price-id");
        field.setReadable(true);
        field.setInternalKey("productPrice");
        var config = new ModuleFormConfigDTO();
        config.setFields(List.of(field));
        var cache = mock(ModuleFormCacheService.class);
        when(cache.getConfig(FormKey.PRODUCT.getKey(), "org")).thenReturn(config);
        var request = new ProductStatisticRequest();
        request.setAggregateFields(List.of(new AggregateField("price", Set.of(Method.SUM))));
        var result = new ListStatisticService(cache).query(FormKey.PRODUCT, request, "user", "org", null,
                (query, org, user, permission, columns) -> {
                    assertEquals("price", columns.getFirst().column());
                    return Map.of("v0_SUM", BigDecimal.TEN);
                });
        assertEquals(BigDecimal.TEN, result.aggregateValues().get("price").get("SUM"));
    }

    @Test
    void aggregatesProductsWithStatusAndNoSubTableColumns() throws Exception {
        var request = new ProductStatisticRequest();
        request.setStatus("1");
        String sql = aggregateSql(ExtProductMapper.class, request, List.of(
                new Column("price", "price", Set.of(Method.SUM, Method.AVG)),
                new Column("custom", null, Set.of(Method.MIN, Method.MAX))));
        assertTrue(sql.contains("p.organization_id = ?") && sql.contains("p.status = ?") && sql.contains("p.name like"));
        assertTrue(sql.contains("p.price") && sql.contains("FROM product_field f"));
        assertTrue(sql.contains("SUM(v0)") && sql.contains("AVG(v0)") && sql.contains("MAX(v1)"));
        assertFalse(sql.contains("ref_sub_id") || sql.contains("row_id"));
    }

    @Test
    void aggregatesPriceListsUsingOnlyMainRowFields() throws Exception {
        String sql = aggregateSql(ExtProductPriceMapper.class, new ListStatisticRequest(),
                List.of(new Column("custom", null, Set.of(Method.SUM, Method.MIN))));
        assertTrue(sql.contains("pp.organization_id = ?") && sql.contains("pp.name like"));
        assertTrue(sql.contains("viewCombine_0") && sql.contains("FROM product_price_field f"));
        assertTrue(sql.contains("f.ref_sub_id") && sql.contains("f.row_id") && sql.contains("MIN(v0)"));
        assertFalse(sql.contains("pp.amount"));
    }

    private String aggregateSql(Class<?> mapper, ListStatisticRequest request, List<Column> fields) throws Exception {
        var configuration = new Configuration();
        configuration.addMapper(CommonMapper.class);
        configuration.addMapper(mapper);
        var filter = new FilterDBCondition();
        filter.setName("custom-filter");
        filter.setCustomField(true);
        filter.setOperator("EQUALS");
        filter.setValue("100");
        var search = new CombineSearch();
        search.setConditions(List.of(filter));
        request.setFilters(List.of(filter));
        request.setCombineSearch(search);
        request.setViewCombineSearch(search);
        request.setKeyword("keyword");
        var statement = configuration.getMappedStatement(mapper.getName() + ".aggregateList");
        var params = Map.of("request", request, "orgId", "org", "fields", fields);
        String sql = statement.getBoundSql(params).getSql().replaceAll("\\s+", " ");
        CCJSqlParserUtil.parse(sql);
        assertTrue(sql.contains("SELECT DISTINCT") && sql.contains("filter_0") && sql.contains("combine_0"));
        assertFalse(sql.contains("order by") || sql.contains("limit"));
        return sql;
    }
}
