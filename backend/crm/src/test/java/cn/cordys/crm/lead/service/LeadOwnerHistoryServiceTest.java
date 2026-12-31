package cn.cordys.crm.lead.service;

import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.crm.lead.domain.Lead;
import cn.cordys.crm.lead.domain.LeadOwner;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LeadOwnerHistoryServiceTest {

    @Mock
    private BaseMapper<Lead> leadMapper;
    @Mock
    private BaseMapper<LeadOwner> leadOwnerMapper;
    @Mock
    private PoolLeadService poolService;
    @Mock
    private ResourcePermissionService permissions;
    @InjectMocks
    private LeadOwnerHistoryService service;

    @Test
    void missingAndOtherOrganizationReturnNoHistory() {
        when(leadMapper.selectByPrimaryKey("missing")).thenReturn(null);
        var foreign = new Lead();
        foreign.setOrganizationId("other");
        when(leadMapper.selectByPrimaryKey("foreign")).thenReturn(foreign);
        assertTrue(service.list("missing", "reader", "org").isEmpty());
        assertTrue(service.list("foreign", "reader", "org").isEmpty());
        verifyNoInteractions(leadOwnerMapper, poolService, permissions);
    }

    @Test
    void privateHistoryRequiresRecordPermissionBeforeQuery() {
        var record = new Lead();
        record.setOrganizationId("org");
        when(leadMapper.selectByPrimaryKey("id")).thenReturn(record);
        doThrow(new GenericException(CrmHttpResultCode.FORBIDDEN)).when(permissions)
                .checkResourcePermission(PermissionConstants.LEAD_MANAGEMENT_READ, "id",
                        FormKey.CLUE.getKey(), "reader", "org");
        assertThrows(GenericException.class, () -> service.list("id", "reader", "org"));
        verifyNoInteractions(leadOwnerMapper, poolService);
    }

    @Test
    void poolHistoryUsesActualPoolAndPermission() {
        var record = new Lead();
        record.setOrganizationId("org");
        record.setInSharedPool(true);
        record.setPoolId("pool");
        when(leadMapper.selectByPrimaryKey("id")).thenReturn(record);
        assertTrue(service.list("id", "reader", "org").isEmpty());
        verify(permissions).checkPermission(PermissionConstants.LEAD_MANAGEMENT_POOL_READ);
        verify(poolService).checkPoolMember("pool", "reader", "org");
        verify(leadOwnerMapper).selectListByLambda(any());
    }
}
