package cn.cordys.crm.customer.service;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.customer.domain.CustomerPool;
import cn.cordys.crm.system.service.UserExtendService;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PoolCustomerMembershipTest {

    private final PoolCustomerService service = new PoolCustomerService();
    @SuppressWarnings("unchecked")
    private final BaseMapper<CustomerPool> poolMapper = mock(BaseMapper.class);
    @SuppressWarnings("unchecked")
    private final BaseMapper<Customer> customerMapper = mock(BaseMapper.class);
    private final UserExtendService userExtendService = mock(UserExtendService.class);
    private final CustomerPool pool = new CustomerPool();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "poolMapper", poolMapper);
        ReflectionTestUtils.setField(service, "customerMapper", customerMapper);
        ReflectionTestUtils.setField(service, "userExtendService", userExtendService);
        pool.setId("pool-id");
        pool.setOrganizationId("org-id");
        pool.setScopeId("[\"member-scope\"]");
        pool.setOwnerId("[\"manager-scope\"]");
        when(poolMapper.selectByPrimaryKey(pool.getId())).thenReturn(pool);
        when(userExtendService.getScopeOwnerIds(List.of("member-scope"), "org-id")).thenReturn(List.of("member"));
        when(userExtendService.getScopeOwnerIds(List.of("manager-scope"), "org-id")).thenReturn(List.of("manager"));
    }

    @ParameterizedTest
    @CsvSource({ "member,true", "manager,true", "outsider,false", "admin,true" })
    void accessIncludesMembersAndAdministrators(String userId, boolean expected) {
        assertEquals(expected, service.hasPoolMember(pool.getId(), userId, "org-id"));
        verify(poolMapper).selectByPrimaryKey(pool.getId());
    }

    @Test
    void missingPoolHasNoAccess() {
        assertFalse(service.hasPoolMember("missing-pool", "admin", "org-id"));
        assertFalse(service.hasPoolMember(null, "admin", "org-id"));
        assertFalse(service.hasPoolMember("", "admin", "org-id"));
        verifyNoInteractions(userExtendService);
    }

    @Test
    void poolInAnotherOrganizationHasNoAccessEvenForAdministrator() {
        assertFalse(service.hasPoolMember(pool.getId(), "admin", "another-org"));
        verifyNoInteractions(userExtendService);
    }

    @Test
    void missingOrganizationHasNoAccess() {
        assertFalse(service.hasPoolMember(pool.getId(), "admin", null));
        assertFalse(service.hasPoolMember(pool.getId(), "admin", ""));
        verifyNoInteractions(userExtendService);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "another-org")
    void memberCheckRejectsForeignOrMissingOrganizationEvenForAdministrator(String orgId) {
        try (MockedStatic<Translator> translator = mockStatic(Translator.class)) {
            assertThrows(GenericException.class, () -> service.checkPoolMember(pool.getId(), "admin", orgId));
        }
        verifyNoInteractions(userExtendService);
    }

    @Test
    void existingMemberCheckUsesOnePoolQuery() {
        assertDoesNotThrow(() -> service.checkPoolMember(pool.getId(), "member", "org-id"));
        verify(poolMapper).selectByPrimaryKey(pool.getId());
    }

    @Test
    void exportSelectionChecksAllRecordsAndTheSelectedPool() {
        List<String> ids = List.of("first", "second");
        Customer first = customer("first");
        Customer second = customer("second");
        when(customerMapper.selectByIds(ids)).thenReturn(List.of(first, second));
        assertArrayEquals(new String[] { "pool-id" }, service.checkExportSelection(ids, "member", "org-id"));
        try (MockedStatic<Translator> ignored = mockStatic(Translator.class)) {
            assertThrows(GenericException.class, () -> service.checkExportSelection(ids, "outsider", "org-id"));
            second.setInSharedPool(false);
            assertThrows(GenericException.class, () -> service.checkExportSelection(ids, "member", "org-id"));
            second.setInSharedPool(true);
            second.setOrganizationId("foreign");
            assertThrows(GenericException.class, () -> service.checkExportSelection(ids, "member", "org-id"));
            when(customerMapper.selectByIds(ids)).thenReturn(List.of(first));
            assertThrows(GenericException.class, () -> service.checkExportSelection(ids, "member", "org-id"));
        }
    }

    @Test
    void multiPoolExportRequiresAccessToEveryPool() {
        List<String> ids = List.of("first", "second");
        Customer second = customer("second");
        second.setPoolId("other");
        when(customerMapper.selectByIds(ids)).thenReturn(List.of(customer("first"), second));
        CustomerPool other = new CustomerPool();
        other.setId("other");
        other.setOrganizationId("org-id");
        other.setScopeId("[]");
        other.setOwnerId("[\"other-managers\"]");
        when(poolMapper.selectByPrimaryKey("other")).thenReturn(other);
        try (MockedStatic<Translator> ignored = mockStatic(Translator.class)) {
            assertThrows(GenericException.class, () -> service.checkExportSelection(ids, "member", "org-id"));
            when(userExtendService.getScopeOwnerIds(List.of("other-managers"), "org-id")).thenReturn(List.of("member"));
            String[] pools = { "pool-id", "other" };
            assertArrayEquals(pools, service.checkExportSelection(ids, "member", "org-id"));
            assertArrayEquals(pools, service.checkExportSelection(ids, "admin", "org-id"));
            other.setOrganizationId("foreign");
            assertThrows(GenericException.class, () -> service.checkExportSelection(ids, "admin", "org-id"));
        }
    }

    private Customer customer(String id) {
        Customer customer = new Customer();
        customer.setId(id);
        customer.setOrganizationId("org-id");
        customer.setPoolId("pool-id");
        customer.setInSharedPool(true);
        return customer;
    }
}
