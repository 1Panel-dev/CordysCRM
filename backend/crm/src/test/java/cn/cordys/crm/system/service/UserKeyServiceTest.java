package cn.cordys.crm.system.service;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.system.domain.UserKey;
import cn.cordys.crm.system.dto.request.UserKeyUpdateRequest;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.security.SessionUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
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
    void ownerCanManageTheirOwnKey(Operation operation) {
        operate(operation);

        verify(mapper).selectByPrimaryKey("key-id");
        if (operation == Operation.DELETE) {
            verify(mapper).deleteByPrimaryKey("key-id");
        } else {
            verify(mapper).updateById(key);
            if (operation == Operation.UPDATE) {
                assertTrue(key.getForever());
                assertEquals(null, key.getExpireTime());
                assertEquals("updated", key.getDescription());
            } else {
                assertEquals(operation == Operation.ENABLE, key.getEnable());
            }
        }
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
