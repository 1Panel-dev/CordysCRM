package cn.cordys.crm.agent.workbench;

import cn.cordys.common.exception.GenericException;
import cn.cordys.context.OrganizationContext;
import cn.cordys.security.SessionUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * 以组织和用户为范围合并工作台的并发生成。强制刷新不读取旧值，生成失败不覆盖已有结果。
 */
@Slf4j
@Service
@RequiredArgsConstructor
class AgentWorkbenchCache {

    private static final Duration CACHE_TTL = Duration.ofDays(1);
    private static final Duration LOCK_WAIT = Duration.ofSeconds(5);
    private static final Duration LOCK_LEASE = Duration.ofMinutes(10);

    private final StringRedisTemplate stringRedisTemplate;
    private final RedissonClient redissonClient;

    String getOrGenerate(String cachePrefix, boolean force, Supplier<String> generator) {
        String cacheKey = cacheKey(cachePrefix);
        if (!force) {
            String cached = readCache(cacheKey);
            if (cached != null) {
                return cached;
            }
        }

        RLock lock = redissonClient.getLock(cacheKey + ":lock");
        if (!tryLock(lock, cacheKey)) {
            String cached = force ? null : readCache(cacheKey);
            if (cached != null) {
                return cached;
            }
            throw new GenericException("工作台正在生成，请稍后重试");
        }
        try {
            if (!force) {
                String cached = readCache(cacheKey);
                if (cached != null) {
                    return cached;
                }
            }
            String content = generator.get();
            writeCache(cacheKey, content);
            return content;
        } finally {
            unlockSafely(lock);
        }
    }

    private static String cacheKey(String cachePrefix) {
        String orgId = OrganizationContext.getOrganizationId();
        String userId = SessionUtils.getUserId();
        if (StringUtils.isAnyBlank(orgId, userId)) {
            throw new GenericException("无法确认工作台数据归属");
        }
        return cachePrefix + orgId + ":" + userId;
    }

    private String readCache(String cacheKey) {
        try {
            return stringRedisTemplate.opsForValue().get(cacheKey);
        } catch (RuntimeException e) {
            log.warn("[smart-workbench] read cache failed: {}", cacheKey, e);
            return null;
        }
    }

    private void writeCache(String cacheKey, String content) {
        try {
            stringRedisTemplate.opsForValue().set(cacheKey, content, CACHE_TTL);
        } catch (RuntimeException e) {
            log.warn("[smart-workbench] write cache failed: {}", cacheKey, e);
        }
    }

    private boolean tryLock(RLock lock, String cacheKey) {
        try {
            return lock.tryLock(LOCK_WAIT.getSeconds(), LOCK_LEASE.getSeconds(), TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (RuntimeException e) {
            log.warn("[smart-workbench] acquire cache lock failed: {}", cacheKey, e);
            return false;
        }
    }

    private void unlockSafely(RLock lock) {
        try {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        } catch (RuntimeException e) {
            log.warn("[smart-workbench] release cache lock failed", e);
        }
    }
}
