package cn.cordys.crm.dashboard.service;

import cn.cordys.common.exception.GenericException;
import cn.cordys.crm.dashboard.domain.Dashboard;
import cn.cordys.crm.dashboard.dto.request.DashboardEditPosRequest;
import cn.cordys.crm.dashboard.dto.request.DashboardPageRequest;
import cn.cordys.crm.dashboard.dto.request.DashboardRenameRequest;
import cn.cordys.crm.dashboard.dto.request.DashboardUpdateRequest;
import cn.cordys.crm.dashboard.mapper.ExtDashboardCollectionMapper;
import cn.cordys.crm.dashboard.mapper.ExtDashboardMapper;
import cn.cordys.mybatis.BaseMapper;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DashboardVisibilityTest {

    @Mock
    private DashboardModuleService dashboardModuleService;
    @Mock
    private ExtDashboardMapper extDashboardMapper;
    @Mock
    private ExtDashboardCollectionMapper extDashboardCollectionMapper;
    @Mock
    private BaseMapper<Dashboard> dashboardMapper;
    @InjectMocks
    private DashboardService service;

    @Test
    void invisibleDashboardCannotBeReadChangedOrCollected() {
        var edit = new DashboardUpdateRequest();
        edit.setId("hidden");
        var rename = new DashboardRenameRequest();
        rename.setId("hidden");
        var move = new DashboardEditPosRequest();
        move.setMoveId("hidden");
        assertThrows(GenericException.class, () -> service.getDashboardDetail("hidden", "u", "org"));
        assertThrows(GenericException.class, () -> service.updateDashboard(edit, "org", "u"));
        assertThrows(GenericException.class, () -> service.rename(rename, "u", "org"));
        assertThrows(GenericException.class, () -> service.editPos(move, "u", "org"));
        assertThrows(GenericException.class, () -> service.delete("hidden", "u", "org"));
        assertThrows(GenericException.class, () -> service.collect("hidden", "u", "org"));
        verify(extDashboardMapper, never()).getDetail("hidden", "org");
        verifyNoInteractions(dashboardMapper, extDashboardCollectionMapper);
    }

    @Test
    void detailUsesCurrentOrganizationAndDepartmentAncestry() {
        var departments = List.of("department", "parent");
        when(dashboardModuleService.getDepartmentIds("u", "org")).thenReturn(departments);
        when(extDashboardMapper.selectVisible("visible", "u", "org", departments)).thenReturn(new Dashboard());
        service.getDashboardDetail("visible", "u", "org");
        verify(extDashboardMapper).getDetail("visible", "org");
    }

    @ParameterizedTest
    @ValueSource(strings = { "u", "admin" })
    void everyQueryRestrictsOrganizationAndAppliesSameVisibility(String userId) {
        var configuration = new Configuration();
        configuration.addMapper(ExtDashboardMapper.class);
        configuration.addMapper(ExtDashboardCollectionMapper.class);
        var parameters = Map.of("request", new DashboardPageRequest(), "id", "d", "orgId", "org", "userId", userId,
                "departmentIds", List.of("dept"));
        for (String method : List.of("selectVisible", "list", "selectDashboardNode", "collectList", "countMyCollect")) {
            String sql = configuration.getMappedStatement(method).getBoundSql(parameters).getSql()
                    .replaceAll("\\s+", " ");
            assertTrue(sql.contains("d.organization_id = ?"), method);
            boolean limited = !"admin".equals(userId);
            assertEquals(limited, sql.contains("d.create_user = ?"), method);
            assertEquals(limited, sql.contains("d.scope_id = '[]'"), method);
            assertEquals(limited, sql.contains("JSON_CONTAINS(d.scope_id, json_array(?))"
                    + " OR JSON_CONTAINS(d.scope_id, json_array(?))"), method);
        }
    }
}
