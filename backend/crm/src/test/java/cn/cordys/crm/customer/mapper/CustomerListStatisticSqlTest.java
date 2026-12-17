package cn.cordys.crm.customer.mapper;

import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.mapper.CommonMapper;
import cn.cordys.common.statistic.ListStatisticMapper.Column;
import cn.cordys.common.statistic.ListStatisticRequest;
import cn.cordys.common.statistic.ListStatisticRequest.Method;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CustomerListStatisticSqlTest {

    @Test
    void aggregatesVisibleCustomersOutsideSharedPools() throws Exception {
        var configuration = new Configuration();
        configuration.addMapper(CommonMapper.class);
        configuration.addMapper(ExtCustomerMapper.class);
        var statement = configuration.getMappedStatement(ExtCustomerMapper.class.getName() + ".aggregateList");
        var request = new ListStatisticRequest();
        request.setKeyword("keyword");
        var scope = new DeptDataPermissionDTO();
        scope.setVisible(true);
        var fields = List.of(new Column("custom-id", null, Set.of(Method.SUM, Method.AVG, Method.MAX, Method.MIN)));
        var params = Map.of("request", request, "orgId", "org", "userId", "user", "dataPermission", scope,
                "fields", fields);
        String sql = statement.getBoundSql(params).getSql().replaceAll("\\s+", " ");
        CCJSqlParserUtil.parse(sql);
        assertTrue(sql.contains("FROM customer_field f") && sql.contains("SUM(v0) AS v0_SUM"));
        assertTrue(sql.contains("c.organization_id = ?") && sql.contains("c.in_shared_pool is false"));
        assertTrue(sql.contains("join customer_collaboration cc") && sql.contains("cc.user_id = ?"));
        assertTrue(sql.contains("c.name like"));
        assertFalse(sql.contains("c.amount") || sql.contains("ref_sub_id") || sql.contains("row_id"));
        assertFalse(sql.contains("order by") || sql.contains("limit"));

        scope.setInvisible(true);
        assertTrue(statement.getBoundSql(params).getSql().toLowerCase(Locale.ROOT).contains("and 0 = 1"));
    }
}
