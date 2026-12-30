package cn.cordys.crm.follow.service;

import cn.cordys.common.dto.FormOptionDTO;
import cn.cordys.common.service.BaseService;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.follow.domain.FollowUpPlan;
import cn.cordys.crm.follow.dto.response.FollowUpPlanListResponse;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.mapper.ExtModuleFieldMapper;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.crm.system.service.ModuleFormService;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

class FollowUpOptionMapTest {

    @Test
    @SuppressWarnings("unchecked")
    void listAndDetailUseThePoolOfEachRelatedResource() {
        var service = new FollowUpPlanService();
        var forms = spy(new ModuleFormService());
        var sources = mock(ExtModuleFieldMapper.class);
        var cache = mock(ModuleFormCacheService.class);
        var config = new ModuleFormConfigDTO();
        config.setFields(List.of());
        when(cache.getBusinessFormConfig(anyString(), anyString())).thenReturn(config);
        doReturn(List.of()).when(forms).getFlattenFormFields(anyString(), anyString());
        ReflectionTestUtils.setField(forms, "extModuleFieldMapper", sources);
        ReflectionTestUtils.setField(service, "moduleFormService", forms);
        ReflectionTestUtils.setField(service, "moduleFormCacheService", cache);
        ReflectionTestUtils.setField(service, "baseService", mock(BaseService.class));
        ReflectionTestUtils.setField(service, "followUpPlanFieldService", mock(FollowUpPlanFieldService.class));
        BaseMapper<FollowUpPlan> plans = mock(BaseMapper.class);
        ReflectionTestUtils.setField(service, "followUpPlanMapper", plans);
        var customer = new FormOptionDTO("c", "客户", false, null);
        var lead = new FormOptionDTO("l", "线索", true, "lead-pool");
        when(sources.getSourceOptionsByIds("customer", List.of("c"))).thenReturn(List.of(customer));
        when(sources.getSourceOptionsByIds("clue", List.of("l"))).thenReturn(List.of(lead));

        var first = new FollowUpPlanListResponse();
        first.setCustomerId("c");
        var second = new FollowUpPlanListResponse();
        second.setClueId("l");
        var rows = service.buildListData(List.of(first, second), "org");
        var options = service.buildOptionMap("org", rows, rows);
        assertEquals(List.of(customer), options.get("customerId"));
        assertEquals(List.of(lead), options.get("clueId"));
        assertFalse(JSON.toJSONString(rows).contains("clueOption"));

        var plan = new FollowUpPlan();
        plan.setId("plan");
        plan.setClueId("l");
        plan.setOrganizationId("org");
        when(plans.selectByPrimaryKey("plan")).thenReturn(plan);
        var detail = service.get("plan", "org");
        assertEquals("线索", detail.getClueName());
        assertEquals(options.get("clueId"), detail.getOptionMap().get("clueId"));
        assertEquals(List.of(), detail.getOptionMap().get("customerId"));
    }
}
