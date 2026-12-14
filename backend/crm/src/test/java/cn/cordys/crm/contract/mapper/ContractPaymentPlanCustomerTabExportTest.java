package cn.cordys.crm.contract.mapper;

import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.mapper.CommonMapper;
import cn.cordys.crm.customer.dto.request.CustomerContractPaymentPlanPageRequest;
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

class ContractPaymentPlanCustomerTabExportTest {

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void selectedExportUsesCustomerTabScopeWithoutPaging(boolean self) {
        var configuration = new Configuration();
        configuration.addMapper(CommonMapper.class);
        configuration.addMapper(ExtCustomerMapper.class);
        configuration.addMapper(ExtContractPaymentPlanMapper.class);
        var request = new CustomerContractPaymentPlanPageRequest();
        request.setCustomerId("customer-a");
        request.setViewId("ALL");
        var scope = new DeptDataPermissionDTO();
        scope.setSelf(self);
        scope.setAll(!self);
        if (!self) {
            scope.setExcludedOwnerIds(Set.of("isolated-owner"));
        }

        var statement = configuration.getMappedStatement(ExtContractPaymentPlanMapper.class.getName() + ".list");
        var parameters = Map.of("request", request, "orgId", "org-a", "userId", "reader",
                "dataPermission", scope, "selectedIds", List.of("mine", "other"));
        var bound = statement.getBoundSql(parameters);
        String sql = bound.getSql().replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
        assertTrue(sql.contains("cpp.organization_id=?"));
        assertTrue(sql.contains("andc.organization_id=?"));
        assertTrue(sql.contains("c.customer_id=?"));
        assertTrue(sql.contains("cpp.idin(?,?)"));
        assertEquals(self, sql.contains("andcpp.owner=?"));
        assertEquals(!self, sql.contains("cpp.ownernotin(?)"));
        assertFalse(sql.contains("limit"));
        assertEquals(List.of("org-a", self ? "reader" : "isolated-owner", "customer-a", "org-a", "mine", "other"),
                bound.getParameterMappings().stream().map(mapping -> {
                    String key = mapping.getProperty();
                    return bound.hasAdditionalParameter(key) ? bound.getAdditionalParameter(key)
                            : configuration.newMetaObject(parameters).getValue(key);
                }).toList());
    }
}
