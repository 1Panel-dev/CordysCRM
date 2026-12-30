package cn.cordys.crm.system.service;

import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.crm.system.constants.LicenseStatus;
import cn.cordys.crm.system.dto.LicenseDTO;
import cn.cordys.crm.system.mapper.ExtLicenseMapper;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.cache.annotation.AnnotationCacheOperationSource;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.cache.interceptor.CacheInterceptor;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.sql.DataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class LicenseServiceTest {

    @Test
    void instanceWithoutExtensionIgnoresSharedLicenseAndLeavesItIntact() {
        var cacheManager = new ConcurrentMapCacheManager("license_cache");
        var cache = cacheManager.getCache("license_cache");
        assertNotNull(cache);
        var cached = new LicenseDTO();
        cached.setStatus(LicenseStatus.VALID.getName());
        cache.put("CORDYS-LICENSE", cached);
        cache.put("CORDYS-LICENSE:XPACK", cached);
        var interceptor = new CacheInterceptor();
        interceptor.setCacheManager(cacheManager);
        interceptor.setCacheOperationSources(new AnnotationCacheOperationSource());
        interceptor.afterPropertiesSet();
        interceptor.afterSingletonsInstantiated();
        try (var beans = mockStatic(CommonBeanFactory.class)) {
            for (boolean installed : new boolean[]{false, true}) {
                beans.when(CommonBeanFactory::packageExists).thenReturn(installed);
                var factory = new ProxyFactory(new LicenseService());
                factory.addAdvice(interceptor);
                var service = (LicenseService) factory.getProxy();
                var expected = installed ? LicenseStatus.VALID : LicenseStatus.NOT_FOUND;
                assertEquals(expected.getName(), service.validate().getStatus());
            }
        }
    }

    @Test
    void cacheMissStillValidatesWithoutOpeningAnExtraTransaction() {
        LicenseService service;
        try (var beans = mockStatic(CommonBeanFactory.class)) {
            beans.when(CommonBeanFactory::packageExists).thenReturn(true);
            service = new LicenseService();
        }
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

        assertEquals(LicenseStatus.INVALID.getName(), proxy.validate().getStatus());
        verify(licenses).get();
        verifyNoInteractions(dataSource);
    }
}
