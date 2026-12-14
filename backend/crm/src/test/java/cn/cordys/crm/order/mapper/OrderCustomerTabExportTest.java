package cn.cordys.crm.order.mapper;

import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.mapper.CommonMapper;
import cn.cordys.crm.customer.dto.request.CustomerOrderPageRequest;
import cn.cordys.crm.customer.mapper.ExtCustomerMapper;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrderCustomerTabExportTest {

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void exportLimitsCustomerTabRowsToSelectedIds(boolean self) {
        var configuration = new Configuration();
        configuration.addMapper(CommonMapper.class);
        configuration.addMapper(ExtCustomerMapper.class);
        configuration.addMapper(ExtOrderMapper.class);
        var request = new CustomerOrderPageRequest();
        request.setCustomerId("customer-a");
        request.setViewId("ALL");
        var scope = new DeptDataPermissionDTO();
        scope.setAll(!self);
        scope.setSelf(self);
        if (!self) {
            scope.setExcludedOwnerIds(Set.of("isolated-owner"));
        }

        var statement = configuration.getMappedStatement(ExtOrderMapper.class.getName() + ".list");
        var bound = statement.getBoundSql(Map.of("request", request, "orgId", "org-a", "userId", "reader",
                "dataPermission", scope, "source", false, "selectedIds", List.of("mine", "other")));
        String sql = bound.getSql().replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
        assertTrue(sql.contains("so.organization_id=?"));
        assertTrue(sql.contains("andcc.organization_id=?"));
        assertTrue(sql.contains("so.customer_id=?"));
        assertTrue(sql.contains("so.idin(?,?)"));
        assertEquals(self, sql.contains("andso.owner=?"));
        assertEquals(!self, sql.contains("so.ownernotin(?)"));
        assertFalse(sql.contains("limit"));
    }
}
