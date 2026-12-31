package cn.cordys.crm.customer.service;

import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.customer.domain.CustomerOwner;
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
class CustomerOwnerHistoryServiceTest {

    @Mock
    private BaseMapper<Customer> customerMapper;
    @Mock
    private BaseMapper<CustomerOwner> customerOwnerMapper;
    @Mock
    private PoolCustomerService poolService;
    @Mock
    private ResourcePermissionService permissions;
    @InjectMocks
    private CustomerOwnerHistoryService service;

    @Test
    void missingAndOtherOrganizationReturnNoHistory() {
        when(customerMapper.selectByPrimaryKey("missing")).thenReturn(null);
        var foreign = new Customer();
        foreign.setOrganizationId("other");
        when(customerMapper.selectByPrimaryKey("foreign")).thenReturn(foreign);
        assertTrue(service.list("missing", "reader", "org").isEmpty());
        assertTrue(service.list("foreign", "reader", "org").isEmpty());
        verifyNoInteractions(customerOwnerMapper, poolService, permissions);
    }

    @Test
    void privateHistoryRequiresRecordPermissionBeforeQuery() {
        var record = new Customer();
        record.setOrganizationId("org");
        when(customerMapper.selectByPrimaryKey("id")).thenReturn(record);
        doThrow(new GenericException(CrmHttpResultCode.FORBIDDEN)).when(permissions)
                .checkResourcePermission(PermissionConstants.CUSTOMER_MANAGEMENT_READ, "id",
                        FormKey.CUSTOMER.getKey(), "reader", "org");
        assertThrows(GenericException.class, () -> service.list("id", "reader", "org"));
        verifyNoInteractions(customerOwnerMapper, poolService);
    }

    @Test
    void poolHistoryUsesActualPoolAndPermission() {
        var record = new Customer();
        record.setOrganizationId("org");
        record.setInSharedPool(true);
        record.setPoolId("pool");
        when(customerMapper.selectByPrimaryKey("id")).thenReturn(record);
        assertTrue(service.list("id", "reader", "org").isEmpty());
        verify(permissions).checkPermission(PermissionConstants.CUSTOMER_MANAGEMENT_POOL_READ);
        verify(poolService).checkPoolMember("pool", "reader", "org");
        verify(customerOwnerMapper).selectListByLambda(any());
    }
}
