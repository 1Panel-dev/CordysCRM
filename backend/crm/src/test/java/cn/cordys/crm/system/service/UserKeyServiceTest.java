package cn.cordys.crm.system.service;

import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.aspectj.dto.LogDTO;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.base.TestUidGenerators;
import cn.cordys.crm.system.domain.UserKey;
import cn.cordys.crm.system.dto.request.UserKeyUpdateRequest;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.security.SessionUtils;
import cn.cordys.security.UserDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class UserKeyServiceTest {
    private final UserKeyService service = new UserKeyService();
    private final BaseMapper<UserKey> mapper = mock(BaseMapper.class);
    private MockedStatic<SessionUtils> session;
    private UserKey key;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "userKeyMapper", mapper);
        session = mockStatic(SessionUtils.class);
        session.when(SessionUtils::getUserId).thenReturn("owner");
        key = new UserKey();
        key.setId("key-id");
        key.setCreateUser("owner");
        key.setEnable(false);
        key.setForever(false);
        key.setExpireTime(1L);
        when(mapper.selectByPrimaryKey("key-id")).thenReturn(key);
    }

    @AfterEach
    void tearDown() {
        session.close();
    }

    @Test
    void userCanCreateMoreThanFiveKeysWithoutExposingCredentialsInLogs() {
        var login = mock(UserLoginService.class);
        var logs = mock(LogService.class);
        ReflectionTestUtils.setField(service, "userLoginService", login);
        ReflectionTestUtils.setField(service, "logService", logs);
        when(login.authenticateUser("owner")).thenReturn(new UserDTO());
        List<UserKey> keys = new ArrayList<>();
        when(mapper.select(any(UserKey.class))).thenReturn(keys);
        when(mapper.insert(any(UserKey.class))).thenAnswer(call -> {
            keys.add(call.getArgument(0));
            return 1;
        });

        OperationLogContext.putEmptySpan();
        try (var beans = mockStatic(CommonBeanFactory.class); var ids = TestUidGenerators.mockIds(beans)) {
            ids.when(IDGenerator::nextStr).thenAnswer(call -> "key-" + keys.size());
            for (int i = 0; i < 6; i++) {
                service.addUserKey("owner");
            }
            assertNull(OperationLogContext.getContext());
        } finally {
            OperationLogContext.clear();
        }

        assertEquals(6, keys.size());
        assertTrue(keys.stream().allMatch(item -> "owner".equals(item.getCreateUser())
                && UserKeyService.isUsable(item, System.currentTimeMillis())));
        assertEquals(6, keys.stream().map(UserKey::getAccessKey).distinct().count());
        var entries = ArgumentCaptor.forClass(LogDTO.class);
        verify(logs, times(6)).add(entries.capture());
        for (int i = 0; i < keys.size(); i++) {
            LogDTO entry = entries.getAllValues().get(i);
            assertEquals(keys.get(i).getId(), entry.getResourceId());
            assertEquals(keys.get(i).getId(), entry.getResourceName());
            assertNull(entry.getModifiedValue());
        }
    }

    @Test
    void keyMustBeEnabledCompleteAndUnexpired() {
        key.setAccessKey("access");
        key.setSecretKey("secret");
        key.setExpireTime(100L);
        assertFalse(UserKeyService.isUsable(key, 99));
        key.setEnable(true);
        assertTrue(UserKeyService.isUsable(key, 99));
        assertFalse(UserKeyService.isUsable(key, 100));
        key.setForever(null);
        assertFalse(UserKeyService.isUsable(key, 99));
        key.setForever(true);
        assertTrue(UserKeyService.isUsable(key, 101));
        key.setSecretKey(" ");
        assertFalse(UserKeyService.isUsable(key, 101));
    }

    @Test
    void keyLookupsUseAnExistingTransactionWithoutStartingOneOrCachingRows() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getAutoCommit()).thenReturn(true);
        var manager = new DataSourceTransactionManager(dataSource);
        var transactions = new TransactionInterceptor();
        transactions.setTransactionManager(manager);
        transactions.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        var factory = new ProxyFactory(service);
        factory.addAdvice(transactions);
        UserKeyService proxy = (UserKeyService) factory.getProxy();
        key.setEnable(true);
        when(mapper.select(any(UserKey.class))).thenAnswer(call -> {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
            return List.of(key);
        }).thenAnswer(call -> {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
            UserKey query = call.getArgument(0);
            assertEquals("synthetic-key", query.getAccessKey());
            assertTrue(query.getEnable());
            return List.of(key);
        }).thenAnswer(call -> {
            assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
            return List.of();
        });

        assertEquals(List.of(key), proxy.getUserKeysInfo("owner"));
        assertEquals(key, proxy.getUserKey("synthetic-key"));
        verify(dataSource, never()).getConnection();

        new TransactionTemplate(manager).executeWithoutResult(ignored -> {
            assertNull(proxy.getUserKey("synthetic-key"));
            assertTrue(proxy.getUserKeysInfo("owner").isEmpty());
        });
        verify(dataSource).getConnection();
        verify(connection).commit();
    }

    @ParameterizedTest
    @EnumSource(Operation.class)
    void ownerCanManageTheirOwnKeyWithoutWritingUnrelatedFields(Operation operation) {
        key.setEnable(operation != Operation.ENABLE);
        key.setDescription("original");
        key.setAccessKey("access");
        key.setSecretKey("secret");
        key.setCreateTime(10L);
        operate(operation);

        verify(mapper).selectByPrimaryKey("key-id");
        if (operation == Operation.DELETE) {
            verify(mapper).deleteByPrimaryKey("key-id");
        } else {
            UserKey expected = new UserKey();
            expected.setId("key-id");
            if (operation == Operation.UPDATE) {
                expected.setForever(true);
                expected.setDescription("updated");
            } else {
                expected.setEnable(operation == Operation.ENABLE);
            }
            verify(mapper).updateById(expected);
        }
        verifyNoMoreInteractions(mapper);
    }

    @Test
    void clearingDescriptionDoesNotChangeStatusOrValidity() {
        key.setEnable(true);
        key.setDescription("original");
        UserKeyUpdateRequest request = new UserKeyUpdateRequest();
        request.setId("key-id");
        request.setDescription("");
        service.updateUserKey(request);

        UserKey expected = new UserKey();
        expected.setId("key-id");
        expected.setDescription("");
        verify(mapper).updateById(expected);
    }

    @Test
    void settingExpiryOnlyUpdatesValidity() {
        key.setForever(true);
        key.setDescription("original");
        UserKeyUpdateRequest request = new UserKeyUpdateRequest();
        request.setId("key-id");
        request.setForever(false);
        request.setExpireTime(200L);
        service.updateUserKey(request);

        UserKey expected = new UserKey();
        expected.setId("key-id");
        expected.setForever(false);
        expected.setExpireTime(200L);
        verify(mapper).updateById(expected);
    }

    @Test
    void temporaryKeyRequiresExpiryEvenIfOneIsAlreadyStored() {
        UserKeyUpdateRequest request = new UserKeyUpdateRequest();
        request.setId("key-id");
        request.setForever(false);
        try (var translations = mockStatic(Translator.class)) {
            translations.when(() -> Translator.get("expire_time_not_null")).thenReturn("Expiry required");
            GenericException exception = assertThrows(GenericException.class, () -> service.updateUserKey(request));
            assertEquals("Expiry required", exception.getMessage());
        }
        verify(mapper).selectByPrimaryKey("key-id");
        verifyNoMoreInteractions(mapper);
    }

    @Test
    void emptyEditChecksOwnershipWithoutIssuingAnEmptyUpdate() {
        UserKeyUpdateRequest request = new UserKeyUpdateRequest();
        request.setId("key-id");
        service.updateUserKey(request);
        verify(mapper).selectByPrimaryKey("key-id");
        verifyNoMoreInteractions(mapper);
    }

    @ParameterizedTest
    @CsvSource({ "DELETE,other", "ENABLE,other", "DISABLE,other", "UPDATE,other",
            "DELETE,admin", "ENABLE,admin", "DISABLE,admin", "UPDATE,admin" })
    void otherUsersCannotManageTheKey(Operation operation, String userId) {
        session.when(SessionUtils::getUserId).thenReturn(userId);

        assertForbiddenWithoutWriting(operation);
    }

    @ParameterizedTest
    @EnumSource(Operation.class)
    void missingIdentityCannotMatchAnOwnerlessKey(Operation operation) {
        session.when(SessionUtils::getUserId).thenReturn(null);
        key.setCreateUser(null);

        assertForbiddenWithoutWriting(operation);
    }

    @ParameterizedTest
    @EnumSource(Operation.class)
    void missingKeyKeepsTheExistingError(Operation operation) {
        when(mapper.selectByPrimaryKey("key-id")).thenReturn(null);
        try (var translations = mockStatic(Translator.class)) {
            translations.when(() -> Translator.get("api_key_not_exist")).thenReturn("API key does not exist");
            GenericException exception = assertThrows(GenericException.class, () -> operate(operation));
            assertEquals("API key does not exist", exception.getMessage());
        }
        verify(mapper).selectByPrimaryKey("key-id");
        verifyNoMoreInteractions(mapper);
    }

    private void assertForbiddenWithoutWriting(Operation operation) {
        GenericException exception = assertThrows(GenericException.class, () -> operate(operation));
        assertEquals(CrmHttpResultCode.FORBIDDEN, exception.getErrorCode());
        verify(mapper).selectByPrimaryKey("key-id");
        verifyNoMoreInteractions(mapper);
    }

    private void operate(Operation operation) {
        switch (operation) {
        case DELETE -> service.deleteUserKey("key-id");
        case ENABLE -> service.enableUserKey("key-id");
        case DISABLE -> service.disableUserKey("key-id");
        case UPDATE -> {
            UserKeyUpdateRequest request = new UserKeyUpdateRequest();
            request.setId("key-id");
            request.setForever(true);
            request.setDescription("updated");
            service.updateUserKey(request);
        }
        }
    }

    private enum Operation {
        DELETE, ENABLE, DISABLE, UPDATE
    }
}
