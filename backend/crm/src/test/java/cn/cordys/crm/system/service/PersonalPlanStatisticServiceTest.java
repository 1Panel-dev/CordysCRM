package cn.cordys.crm.system.service;

import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.permission.PermissionCache;
import cn.cordys.crm.follow.dto.request.FollowUpPlanPageRequest;
import cn.cordys.crm.follow.dto.response.FollowUpPlanStatisticResponse;
import cn.cordys.crm.follow.mapper.ExtFollowUpPlanMapper;
import cn.cordys.crm.system.domain.Module;
import cn.cordys.mybatis.BaseMapper;
import com.github.pagehelper.PageHelper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class PersonalPlanStatisticServiceTest {

    private final PersonalCenterService service = new PersonalCenterService();
    private final PermissionCache permissions = mock(PermissionCache.class);
    private final ExtFollowUpPlanMapper plans = mock(ExtFollowUpPlanMapper.class);
    @SuppressWarnings("unchecked")
    private final BaseMapper<Module> modules = mock(BaseMapper.class);

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "permissionCache", permissions);
        ReflectionTestUtils.setField(service, "moduleMapper", modules);
        ReflectionTestUtils.setField(service, "extFollowUpPlanMapper", plans);
    }

    @AfterEach
    void clearPage() {
        PageHelper.clearPage();
    }

    @ParameterizedTest
    @ValueSource(strings = { "user", "admin" })
    void aggregatesAllPreparedPlansOfCurrentOwnerInEnabledReadableModules(String user) {
        when(permissions.getPermissionIds("user", "org")).thenReturn(Set.of(
                PermissionConstants.CUSTOMER_MANAGEMENT_READ, PermissionConstants.OPPORTUNITY_MANAGEMENT_READ));
        when(modules.selectListByLambda(any())).thenReturn(List.of(module("business"), module("clue")));
        var types = user.equals("admin") ? List.of("OPPORTUNITY", "CLUE") : List.of("OPPORTUNITY");
        var counts = new FollowUpPlanStatisticResponse();
        counts.setTotal(1250);
        counts.setScanned(1200);
        counts.setToday(100);
        counts.setOverdue48h(300);
        when(plans.selectPersonalPlanStatistic(any(), eq(user), eq("org"), eq(types), anyLong(), anyLong(), anyLong()))
                .thenReturn(counts);

        long before = System.currentTimeMillis();
        var actual = service.getPlanStatistic(user, "org");
        long after = System.currentTimeMillis();
        assertSame(counts, actual);
        assertNull(PageHelper.getLocalPage());
        verify(modules).selectListByLambda(argThat(query -> query.getParams().containsValue("org")
                && query.getParams().containsValue(true)));
        var request = ArgumentCaptor.forClass(FollowUpPlanPageRequest.class);
        var start = ArgumentCaptor.forClass(Long.class);
        var end = ArgumentCaptor.forClass(Long.class);
        var cutoff = ArgumentCaptor.forClass(Long.class);
        verify(plans).selectPersonalPlanStatistic(request.capture(), eq(user), eq("org"), eq(types), start.capture(),
                end.capture(), cutoff.capture());
        verifyNoMoreInteractions(plans);
        assertTrue(request.getValue().isMyPlan());
        assertEquals("PREPARED", request.getValue().getStatus());
        assertNull(request.getValue().getKeyword());
        long now = cutoff.getValue() + Duration.ofHours(48).toMillis();
        assertTrue(before <= now && now <= after);
        var zone = ZoneId.of("Asia/Shanghai");
        var today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        assertEquals(today.atStartOfDay(zone).toInstant().toEpochMilli(), start.getValue());
        assertEquals(today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), end.getValue());
    }

    @Test
    void missingContextCannotBroadenScope() {
        assertEquals(new FollowUpPlanStatisticResponse(), service.getPlanStatistic(null, "org"));
        assertEquals(new FollowUpPlanStatisticResponse(), service.getPlanStatistic("user", " "));
        verifyNoInteractions(permissions, modules, plans);
    }

    @Test
    void permissionsFromAnotherOrganizationCannotGrantListOrStatisticAccess() {
        when(permissions.getPermissionIds("user", "other-org"))
                .thenReturn(Set.of(PermissionConstants.CUSTOMER_MANAGEMENT_READ));
        when(permissions.getPermissionIds("user", "org")).thenReturn(Set.of(PermissionConstants.LEAD_MANAGEMENT_READ));
        when(modules.selectListByLambda(any())).thenReturn(List.of(module("customer")));
        var request = new FollowUpPlanPageRequest();
        request.setMyPlan(true);
        request.setStatus("PREPARED");
        request.setCurrent(1);
        request.setPageSize(10);
        var page = service.getPlanList(request, "user", "org");
        assertTrue(page.getList().isEmpty());
        assertEquals(0, page.getTotal());
        assertNull(PageHelper.getLocalPage());
        assertEquals(new FollowUpPlanStatisticResponse(), service.getPlanStatistic("user", "org"));
        verify(permissions, times(2)).getPermissionIds("user", "org");
        verifyNoMoreInteractions(permissions);
        verifyNoInteractions(plans);
    }

    private Module module(String key) {
        var module = new Module();
        module.setModuleKey(key);
        return module;
    }
}
