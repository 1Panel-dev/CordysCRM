package cn.cordys.crm.agent.workbench;

import cn.cordys.common.exception.GenericException;
import cn.cordys.context.OrganizationContext;
import cn.cordys.security.SessionUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AgentWorkbenchCacheTest {

    private static final String PREFIX = "smart:ai-summary:";
    private static final String KEY = PREFIX + "org:user";

    @Mock
    private StringRedisTemplate redis;
    @Mock
    private ValueOperations<String, String> values;
    @Mock
    private RedissonClient locks;
    @Mock
    private RLock lock;
    @Mock
    private MockedStatic<OrganizationContext> organization;
    @Mock
    private MockedStatic<SessionUtils> session;

    private AgentWorkbenchCache cache() {
        organization.when(OrganizationContext::getOrganizationId).thenReturn("org");
        session.when(SessionUtils::getUserId).thenReturn("user");
        return new AgentWorkbenchCache(redis, locks);
    }

    @Test
    void missingIdentityNeverReachesRedis() {
        var cache = new AgentWorkbenchCache(redis, locks);
        assertThrows(GenericException.class, () -> cache.getOrGenerate(PREFIX, false, () -> "invalid"));
        verifyNoInteractions(redis, locks);
    }

    @Test
    void rechecksCacheAfterWaitingForAnotherGenerator() throws InterruptedException {
        var cache = cache();
        when(redis.opsForValue()).thenReturn(values);
        when(values.get(KEY)).thenReturn(null, "ready");
        when(locks.getLock(KEY + ":lock")).thenReturn(lock);
        when(lock.tryLock(5, 600, TimeUnit.SECONDS)).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        assertEquals("ready", cache.getOrGenerate(PREFIX, false, () -> {
            throw new AssertionError("不能重复调用模型");
        }));
        verify(lock).unlock();
    }

    @Test
    void forcedRefreshSkipsCacheAndDoesNotUnlockAnotherHolder() throws InterruptedException {
        var cache = cache();
        when(redis.opsForValue()).thenReturn(values);
        when(locks.getLock(KEY + ":lock")).thenReturn(lock);
        when(lock.tryLock(5, 600, TimeUnit.SECONDS)).thenReturn(true);
        assertEquals("fresh", cache.getOrGenerate(PREFIX, true, () -> "fresh"));
        verify(values, never()).get(KEY);
        verify(values).set(KEY, "fresh", Duration.ofDays(1));
        verify(lock, never()).unlock();
    }

    @Test
    void generationFailureReleasesLockWithoutReplacingContent() throws InterruptedException {
        var cache = cache();
        when(locks.getLock(KEY + ":lock")).thenReturn(lock);
        when(lock.tryLock(5, 600, TimeUnit.SECONDS)).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        assertThrows(IllegalStateException.class, () -> cache.getOrGenerate(PREFIX, true, () -> {
            throw new IllegalStateException("failed");
        }));
        verifyNoInteractions(redis);
        verify(lock).unlock();
    }
}
