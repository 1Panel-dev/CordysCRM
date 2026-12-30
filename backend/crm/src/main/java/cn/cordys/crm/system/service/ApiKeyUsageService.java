package cn.cordys.crm.system.service;

import cn.cordys.aspectj.constants.RequestSource;
import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.exception.GenericException;
import cn.cordys.crm.system.dto.response.ApiKeyUsageResponse;
import cn.cordys.crm.system.dto.response.ApiKeyUserUsage;
import cn.cordys.crm.system.mapper.ExtUserMapper;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.EnumUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 按密钥归属用户和请求来源异步记录使用量。统计只用于审计，不参与认证或请求准入。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ApiKeyUsageService {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final int RETENTION_DAYS = 365;
    private static final String KEY_PREFIX = "crm:api:user-usage:";
    private static final List<RequestSource> SOURCES =
            List.of(RequestSource.SKILL, RequestSource.MCP, RequestSource.API);
    private static final DefaultRedisScript<Long> INCREMENT = new DefaultRedisScript<>("""
            local count = redis.call('HINCRBY', KEYS[1], ARGV[1], 1)
            redis.call('EXPIREAT', KEYS[1], ARGV[2])
            return count
            """, Long.class);

    private final StringRedisTemplate redis;
    private final ExtUserMapper userMapper;
    private final ThreadPoolExecutor recorder = new ThreadPoolExecutor(
            1, 1, 0, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(1024),
            Thread.ofPlatform().name("api-key-usage-", 0).daemon(true).factory(),
            new ThreadPoolExecutor.AbortPolicy());
    private final AtomicLong nextWarningTime = new AtomicLong();

    /** 已认证的 API 请求仅接受约定的来源，页面标记和未知值统一记为 API。 */
    public static RequestSource normalizeSource(String source) {
        RequestSource normalized = EnumUtils.getEnumIgnoreCase(RequestSource.class, StringUtils.trim(source));
        return normalized != null && SOURCES.contains(normalized) ? normalized : RequestSource.API;
    }

    /**
     * 调用方须在验签成功后传入密钥所属用户。统计队列饱和或 Redis 故障时放弃本次统计。
     */
    public void record(String userId, String source) {
        if (StringUtils.isBlank(userId)) {
            return;
        }
        RequestSource normalized = normalizeSource(source);
        LocalDate date = LocalDate.now(ZONE);
        String field = userId + ":" + normalized.name();
        try {
            recorder.execute(() -> write(date, field));
        } catch (RejectedExecutionException e) {
            warnOncePerMinute(e);
        }
    }

    private void write(LocalDate date, String field) {
        long expiresAt = date.plusDays(RETENTION_DAYS).atStartOfDay(ZONE).toEpochSecond();
        try {
            redis.execute(INCREMENT, List.of(KEY_PREFIX + date), field, String.valueOf(expiresAt));
        } catch (RuntimeException e) {
            warnOncePerMinute(e);
        }
    }

    private void warnOncePerMinute(RuntimeException e) {
        long now = System.currentTimeMillis();
        long next = nextWarningTime.get();
        if (now >= next && nextWarningTime.compareAndSet(next, now + 60_000)) {
            log.warn("API 调用统计已丢弃，业务请求不受影响（{}）", e.getClass().getSimpleName());
        }
    }

    @PreDestroy
    public void close() {
        recorder.shutdownNow();
    }

    /**
     * 查询全部留存数据，含当天。
     */
    public ApiKeyUsageResponse queryAll() {
        LocalDate end = LocalDate.now(ZONE);
        return readUsage(end.minusDays(RETENTION_DAYS - 1), end, null);
    }

    /**
     * 按北京时间自然日汇总，含首尾两天。未指定时间时默认最近 30 天。
     */
    public ApiKeyUsageResponse query(LocalDate startDate, LocalDate endDate, String userId) {
        LocalDate today = LocalDate.now(ZONE);
        LocalDate end = endDate == null ? today : endDate;
        LocalDate start = startDate == null ? end.minusDays(29) : startDate;
        if (start.isAfter(today) || end.isAfter(today)) {
            throw new GenericException("统计日期不能晚于今天");
        }
        if (start.isAfter(end)) {
            throw new GenericException("开始日期不能晚于结束日期");
        }
        if (ChronoUnit.DAYS.between(start, end) >= RETENTION_DAYS) {
            throw new GenericException("查询范围不能超过365个自然日");
        }
        if (start.isBefore(today.minusDays(RETENTION_DAYS - 1))) {
            throw new GenericException("仅支持查询最近365个自然日的数据");
        }

        return readUsage(start, end, StringUtils.trimToNull(userId));
    }

    private ApiKeyUsageResponse readUsage(LocalDate start, LocalDate end, String selectedUser) {
        Map<String, ApiKeyUserUsage> usage = new HashMap<>();
        HashOperations<String, String, String> hashes = redis.opsForHash();
        List<String> fields = selectedUser == null ? List.of()
                : SOURCES.stream().map(source -> selectedUser + ":" + source.name()).toList();
        for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
            String key = KEY_PREFIX + date;
            if (selectedUser == null) {
                hashes.entries(key).forEach((field, value) -> addCount(usage, field, value));
            } else {
                List<String> values = hashes.multiGet(key, fields);
                for (int i = 0; i < fields.size(); i++) {
                    addCount(usage, fields.get(i), values.get(i));
                }
            }
        }

        List<ApiKeyUserUsage> users = usage.values().stream()
                .sorted(Comparator.comparingLong(ApiKeyUserUsage::getTotalCount).reversed()
                        .thenComparing(ApiKeyUserUsage::getUserId))
                .toList();
        if (!users.isEmpty()) {
            List<String> userIds = users.stream().map(ApiKeyUserUsage::getUserId).toList();
            for (OptionDTO option : userMapper.selectUserOptionByIds(userIds)) {
                ApiKeyUserUsage user = usage.get(option.getIdAsString());
                if (user != null && StringUtils.isNotBlank(option.getName())) {
                    user.setUserName(option.getName());
                }
            }
        }

        ApiKeyUsageResponse response = new ApiKeyUsageResponse();
        response.setStartDate(start);
        response.setEndDate(end);
        response.setUsers(users);
        response.setUserCount(users.size());
        for (ApiKeyUserUsage user : users) {
            response.setSkillCount(response.getSkillCount() + user.getSkillCount());
            response.setMcpCount(response.getMcpCount() + user.getMcpCount());
            response.setApiCount(response.getApiCount() + user.getApiCount());
            response.setTotalCount(response.getTotalCount() + user.getTotalCount());
        }
        return response;
    }

    private void addCount(Map<String, ApiKeyUserUsage> usage, String field, String value) {
        int separator = field.lastIndexOf(':');
        if (separator <= 0 || value == null) {
            return;
        }
        RequestSource source = EnumUtils.getEnum(RequestSource.class, field.substring(separator + 1));
        if (source == null || !SOURCES.contains(source)) {
            return;
        }
        long count = Long.parseLong(value);
        if (count <= 0) {
            return;
        }
        String userId = field.substring(0, separator);
        ApiKeyUserUsage user = usage.computeIfAbsent(userId, id -> {
            ApiKeyUserUsage item = new ApiKeyUserUsage();
            item.setUserId(id);
            item.setUserName(id);
            return item;
        });
        switch (source) {
            case SKILL -> user.setSkillCount(user.getSkillCount() + count);
            case MCP -> user.setMcpCount(user.getMcpCount() + count);
            case API -> user.setApiCount(user.getApiCount() + count);
        }
        user.setTotalCount(user.getTotalCount() + count);
    }
}
