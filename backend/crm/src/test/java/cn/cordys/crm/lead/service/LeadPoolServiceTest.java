package cn.cordys.crm.lead.service;

import cn.cordys.crm.lead.domain.Lead;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LeadPoolServiceTest {

    @Test
    @SuppressWarnings("unchecked")
    void checkNoPickIgnoresTransitionedLead() {
        BaseMapper<Lead> leadMapper = mock(BaseMapper.class);
        LeadPoolService service = new LeadPoolService();
        ReflectionTestUtils.setField(service, "leadMapper", leadMapper);

        Lead lead = new Lead();
        when(leadMapper.selectListByLambda(any())).thenReturn(List.of(lead));
        assertTrue(service.checkNoPick("pool-id"));

        lead.setTransitionId("external-customer-id");
        assertFalse(service.checkNoPick("pool-id"));
    }
}
