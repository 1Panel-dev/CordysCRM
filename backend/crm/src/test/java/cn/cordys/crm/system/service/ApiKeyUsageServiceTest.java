package cn.cordys.crm.system.service;

import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.exception.GenericException;
import cn.cordys.crm.system.dto.response.ApiKeyUsageResponse;
import cn.cordys.crm.system.dto.response.ApiKeyUserUsage;
import cn.cordys.crm.system.mapper.ExtUserMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ApiKeyUsageServiceTest {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final String PREFIX = "crm:api:user-usage:";

    private final LocalDate today = LocalDate.now(ZONE);
    private final FakeRedis redis = new FakeRedis();
    private final ExtUserMapper users = mock(ExtUserMapper.class);
    private final ApiKeyUsageService service = new ApiKeyUsageService(redis, users);

    @AfterEach
    void closeRecorder() {
        service.close();
    }

    @Test
    void recordNormalizesSourcesAndUsesAFixedShanghaiExpiryWithoutBlockingOnRedisFailure() throws Exception {
        String[] sources = {" skill ", "Skill", "SKILL", "mCp", " mcp ", "MCP", "api", "Api", " API ", null, "WEB", "other"};
        String[] expected = {"SKILL", "SKILL", "SKILL", "MCP", "MCP", "MCP", "API", "API", "API", "API", "API", "API"};
        for (int i = 0; i < sources.length; i++) {
            service.record("u1", sources[i]);
            awaitRecorder();
            assertEquals(List.of(PREFIX + today), redis.lastKeys);
            assertEquals("u1:" + expected[i], redis.lastArgs[0]);
            assertEquals(String.valueOf(today.plusDays(365).atStartOfDay(ZONE).toEpochSecond()), redis.lastArgs[1]);
            assertNotNull(redis.lastScript);
        }
        service.record("  ", "SKILL");
        assertEquals(sources.length, redis.writes);

        redis.failWrites = true;
        assertDoesNotThrow(() -> service.record("u1", "MCP"));
        awaitRecorder();
    }

    @Test
    void blockedRedisAndAFullQueueNeverRunOnTheRequestThread() throws Exception {
        redis.forbiddenThread = Thread.currentThread();
        redis.writeStarted = new CountDownLatch(1);
        redis.releaseWrite = new CountDownLatch(1);
        try {
            service.record("u1", "SKILL");
            assertTrue(redis.writeStarted.await(5, TimeUnit.SECONDS));

            for (int i = 0; i < 1024; i++) {
                service.record("u1", "API");
            }
            assertEquals(1024, recorder().getQueue().size());
            assertDoesNotThrow(() -> service.record("u2", "MCP"));
            assertEquals(1024, recorder().getQueue().size());
            assertEquals(1, redis.writes);
        } finally {
            service.close();
            redis.releaseWrite.countDown();
        }
    }

    @Test
    void closedRecorderDropsNewStatisticsWithoutThrowing() {
        service.close();

        assertDoesNotThrow(() -> service.record("u1", "API"));
        assertEquals(0, redis.writes);
    }

    @Test
    void querySumsTheSameUserRowsAcrossDaysAndKeepsUnmatchedUsers() {
        seedCounts();

        ApiKeyUsageResponse response = service.query(today.minusDays(1), today, null);

        assertEquals(List.of("u1", "u2", "missing"),
                response.getUsers().stream().map(ApiKeyUserUsage::getUserId).toList());
        assertEquals("用户一", response.getUsers().getFirst().getUserName());
        assertEquals("missing", response.getUsers().getLast().getUserName());
        assertEquals(3, response.getUserCount());
        assertEquals(3, response.getSkillCount());
        assertEquals(3, response.getMcpCount());
        assertEquals(3, response.getApiCount());
        assertEquals(9, response.getTotalCount());
        assertEquals(response.getTotalCount(),
                response.getUsers().stream().mapToLong(ApiKeyUserUsage::getTotalCount).sum());

        ApiKeyUsageResponse filtered = service.query(today.minusDays(1), today, "u2");
        assertEquals(1, filtered.getUserCount());
        assertEquals("u2", filtered.getUsers().getFirst().getUserId());
        assertEquals(4, filtered.getTotalCount());
        assertEquals(1, filtered.getSkillCount());
        assertEquals(3, filtered.getMcpCount());
    }

    @Test
    void dailyUsagePreservesActualCountsBeyondOneThousandCalls() {
        redis.hashes.put(PREFIX + today, Map.of("u1:API", "1001", "u1:MCP", "2", "u1:SKILL", "3"));

        ApiKeyUsageResponse response = service.query(today, today, "u1");

        assertEquals(1001, response.getApiCount());
        assertEquals(1006, response.getTotalCount());
        assertEquals(1006, response.getUsers().getFirst().getTotalCount());
    }

    @Test
    void dateDefaultsAndRetentionBoundariesAreValidatedBeforeReadingRedis() {
        ApiKeyUsageResponse response = service.query(null, null, null);
        assertEquals(today.minusDays(29), response.getStartDate());
        assertEquals(today, response.getEndDate());
        assertEquals(0, response.getTotalCount());
        assertEquals(30, redis.reads);

        assertThrows(GenericException.class, () -> service.query(today, today.plusDays(1), null));
        assertThrows(GenericException.class, () -> service.query(today, today.minusDays(1), null));
        assertThrows(GenericException.class, () -> service.query(today.minusDays(365), today, null));
        assertThrows(GenericException.class, () -> service.query(today.minusDays(365), today.minusDays(365), null));
        assertEquals(30, redis.reads);

        assertDoesNotThrow(() -> service.query(today.minusDays(364), today, null));
    }

    @Test
    void fullQueryIncludesTheWholeRetentionWindowAndAllUsers() {
        seedCounts();
        redis.hashes.put(PREFIX + today.minusDays(364), Map.of("oldest-user:API", "7"));
        redis.hashes.put(PREFIX + today.minusDays(365), Map.of("expired-user:API", "100"));

        ApiKeyUsageResponse response = service.queryAll();

        assertEquals(today.minusDays(364), response.getStartDate());
        assertEquals(today, response.getEndDate());
        assertEquals(365, redis.reads);
        assertEquals(4, response.getUserCount());
        assertEquals(16, response.getTotalCount());
        assertEquals(3, response.getSkillCount());
        assertEquals(3, response.getMcpCount());
        assertEquals(10, response.getApiCount());
        assertEquals(List.of("oldest-user", "u1", "u2", "missing"),
                response.getUsers().stream().map(ApiKeyUserUsage::getUserId).toList());
    }

    private ThreadPoolExecutor recorder() throws ReflectiveOperationException {
        Field field = ApiKeyUsageService.class.getDeclaredField("recorder");
        field.setAccessible(true);
        return (ThreadPoolExecutor) field.get(service);
    }

    private void awaitRecorder() throws Exception {
        recorder().submit(() -> {}).get(5, TimeUnit.SECONDS);
    }

    private void seedCounts() {
        when(users.selectUserOptionByIds(anyList())).thenReturn(List.of(new OptionDTO("u1", "用户一")));
        redis.hashes.put(PREFIX + today, Map.of("u1:SKILL", "2", "u2:MCP", "3", "missing:API", "1"));
        redis.hashes.put(PREFIX + today.minusDays(1), Map.of("u1:API", "2", "u2:SKILL", "1", "ignored:TOTAL", "500"));
    }

    private static class FakeRedis extends StringRedisTemplate {
        private final Map<String, Map<Object, Object>> hashes = new HashMap<>();
        private List<String> lastKeys;
        private Object[] lastArgs;
        private String lastScript;
        private int writes;
        private int reads;
        private boolean failWrites;
        private Thread forbiddenThread;
        private CountDownLatch writeStarted;
        private CountDownLatch releaseWrite;

        @Override
        public <T> T execute(RedisScript<T> script, List<String> keys, Object... args) {
            if (Thread.currentThread() == forbiddenThread) {
                throw new AssertionError("Statistics must never access Redis on the request thread");
            }
            writes++;
            lastKeys = keys;
            lastArgs = args;
            lastScript = script.getScriptAsString();
            if (writeStarted != null) {
                writeStarted.countDown();
                try {
                    releaseWrite.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new RedisConnectionFailureException("synthetic interrupted write");
                }
            }
            if (failWrites) {
                throw new RedisConnectionFailureException("synthetic failure");
            }
            return null;
        }

        @Override
        @SuppressWarnings("unchecked")
        public <HK, HV> HashOperations<String, HK, HV> opsForHash() {
            return (HashOperations<String, HK, HV>) Proxy.newProxyInstance(HashOperations.class.getClassLoader(),
                    new Class<?>[]{HashOperations.class}, (proxy, method, args) -> {
                        reads++;
                        Map<Object, Object> hash = hashes.getOrDefault((String) args[0], Map.of());
                        return switch (method.getName()) {
                            case "entries" -> hash;
                            case "multiGet" -> ((Collection<?>) args[1]).stream().map(hash::get).toList();
                            default -> throw new AssertionError("Unexpected Redis method: " + method.getName());
                        };
                    });
        }
    }
}
