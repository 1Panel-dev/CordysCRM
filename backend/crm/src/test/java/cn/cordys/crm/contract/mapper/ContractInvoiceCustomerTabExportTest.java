package cn.cordys.crm.contract.mapper;

import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.mapper.CommonMapper;
import cn.cordys.crm.customer.dto.request.CustomerContractInvoicePageRequest;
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

class ContractInvoiceCustomerTabExportTest {

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void exportLimitsCustomerTabRowsToSelectedIds(boolean self) {
        var configuration = new Configuration();
        configuration.addMapper(CommonMapper.class);
        configuration.addMapper(ExtCustomerMapper.class);
        configuration.addMapper(ExtContractInvoiceMapper.class);
        var request = new CustomerContractInvoicePageRequest();
        request.setCustomerId("customer-a");
        request.setViewId("ALL");
        var scope = new DeptDataPermissionDTO();
        scope.setAll(!self);
        scope.setSelf(self);
        if (!self) {
            scope.setExcludedOwnerIds(Set.of("isolated-owner"));
        }

        var statement = configuration.getMappedStatement(ExtContractInvoiceMapper.class.getName() + ".list");
        var bound = statement.getBoundSql(Map.of("request", request, "orgId", "org-a", "userId", "reader",
                "dataPermission", scope, "selectedIds", List.of("mine", "other")));
        String sql = bound.getSql().replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
        assertTrue(sql.contains("ci.organization_id=?"));
        assertTrue(sql.contains("andc.organization_id=?"));
        assertTrue(sql.contains("c.customer_id=?"));
        assertTrue(sql.contains("ci.idin(?,?)"));
        assertEquals(self, sql.contains("andci.owner=?"));
        assertEquals(!self, sql.contains("ci.ownernotin(?)"));
        assertFalse(sql.contains("limit"));
    }
}
