package cn.cordys.crm.system.service;

import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.crm.system.mapper.ExtLicenseMapper;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.sql.DataSource;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class LicenseServiceTest {

    @Test
    void cacheMissStillValidatesWithoutOpeningAnExtraTransaction() {
        var service = new LicenseService();
        var licenses = mock(ExtLicenseMapper.class);
        ReflectionTestUtils.setField(service, "extLicenseMapper", licenses);
        var dataSource = mock(DataSource.class);
        var transactions = new TransactionInterceptor();
        transactions.setTransactionManager(new DataSourceTransactionManager(dataSource));
        transactions.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        var factory = new ProxyFactory(service);
        factory.addAdvice(transactions);
        var proxy = (LicenseService) factory.getProxy();
        when(licenses.get()).thenAnswer(invocation -> {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
            return null;
        });

        try (var beans = mockStatic(CommonBeanFactory.class)) {
            assertNotNull(proxy.validate());
            beans.verify(CommonBeanFactory::packageExists);
        }
        verify(licenses).get();
        verifyNoInteractions(dataSource);
    }
}
