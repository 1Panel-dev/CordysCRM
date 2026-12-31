package cn.cordys.crm.product.mapper;

import cn.cordys.common.dto.condition.CombineSearch;
import cn.cordys.common.dto.condition.FilterDBCondition;
import cn.cordys.common.mapper.CommonMapper;
import cn.cordys.crm.product.dto.request.ProductPageRequest;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 数据源按产品主键解析名称时，即便产品没有任何自定义字段值也应能匹配。
 */
class ProductIdFilterSqlTest {

    @ParameterizedTest
    @CsvSource({ "false, 1", "false,", "true, 1", "true," })
    void productIdUsesMainTableInFiltersAndCombinedSearch(boolean combined, String status) throws Exception {
        var condition = new FilterDBCondition();
        condition.setName("id");
        condition.setOperator("IN");
        condition.setType("INPUT");
        condition.setValue(List.of("product-a", "product-b"));
        var request = new ProductPageRequest();
        request.setStatus(status);
        if (combined) {
            var search = new CombineSearch();
            search.setConditions(List.of(condition));
            request.setCombineSearch(search);
        } else {
            request.setFilters(List.of(condition));
        }

        var configuration = new Configuration();
        configuration.addMapper(CommonMapper.class);
        configuration.addMapper(ExtProductMapper.class);
        var statement = configuration.getMappedStatement(ExtProductMapper.class.getName() + ".list");
        var boundSql = statement.getBoundSql(Map.of("request", request, "orgId", "org-a"));
        CCJSqlParserUtil.parse(boundSql.getSql());
        String sql = boundSql.getSql().replaceAll("\\s+", "");
        assertTrue(sql.contains("p.organization_id=?"));
        assertEquals(status != null, sql.contains("p.status=?"));
        assertTrue(sql.contains("p.idin(?,?)"));
        assertFalse(sql.contains("product_field"), "按产品主键筛选不应连接动态字段表");
    }
}
