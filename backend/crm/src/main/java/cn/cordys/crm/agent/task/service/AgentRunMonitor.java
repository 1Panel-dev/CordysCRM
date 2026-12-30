package cn.cordys.crm.agent.task.service;

import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.client.AgentRunClient;
import cn.cordys.crm.agent.client.AgentRunFailure;
import cn.cordys.crm.agent.client.AgentRunResult;
import cn.cordys.crm.agent.service.AgentUsageRecorder;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import reactor.core.Disposable;
import reactor.core.Disposables;
import reactor.core.publisher.Flux;
import reactor.util.retry.Retry;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 消费后台 Agent Run 的终态事件。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AgentRunMonitor {

    private static final String KEY_PREFIX = "agent:run-monitor:";
    private static final Duration MONITOR_TTL = Duration.ofDays(1);

    private final AgentRunClient agentRunClient;
    private final AgentTaskExecuteLogService executeLogService;
    private final AgentUsageRecorder usageRecorder;
    private final StringRedisTemplate stringRedisTemplate;
    private final Map<String, Disposable> subscriptions = new ConcurrentHashMap<>();

    private static String terminalMessage(String event, Map<String, Object> data) {
        if ("run.completed".equals(event)) {
            return data.get("output") instanceof Map<?, ?> output && output.get("text") instanceof String text
                    ? text : "";
        }
        if (data.get("error") instanceof Map<?, ?> error
                && error.get("message") instanceof String message && !message.isBlank()) {
            return message;
        }
        return "run.cancelled".equals(event) ? "任务已取消" : "任务执行失败";
    }

    private static String key(String runId) {
        return KEY_PREFIX + runId;
    }

    @PostConstruct
    void recover() {
        ScanOptions options = ScanOptions.scanOptions().match(KEY_PREFIX + "*").count(100).build();
        try (Cursor<String> cursor = stringRedisTemplate.scan(options)) {
            if (cursor == null) {
                return;
            }
            while (cursor.hasNext()) {
                MonitorEntry entry = read(cursor.next());
                if (entry != null) {
                    attach(entry);
                }
            }
        } catch (RuntimeException e) {
            log.warn("[agent-run-monitor] recovery failed", e);
        }
    }

    @PreDestroy
    void stop() {
        subscriptions.values().forEach(Disposable::dispose);
        subscriptions.clear();
    }

    public void watchTask(String runId, String userId, String orgId, String modelId) {
        watch(new MonitorEntry(runId, userId, orgId, modelId, AgentUsageRecorder.SYSTEM_USER, true));
    }

    public void watchUsage(String runId, String userId, String orgId, String modelId, String usageUserId) {
        watch(new MonitorEntry(runId, userId, orgId, modelId, usageUserId, false));
    }

    private void watch(MonitorEntry entry) {
        try {
            stringRedisTemplate.opsForValue().set(key(entry.runId()), JSON.toJSONString(entry), MONITOR_TTL);
        } catch (RuntimeException e) {
            log.atWarn().setCause(e).addArgument(entry::runId).log("[agent-run-monitor] persist failed: runId={}");
        }
        attach(entry);
    }

    private void attach(MonitorEntry entry) {
        // 先登记再订阅，否则缺钥等同步失败会在清理后重新留下已结束的订阅。
        Disposable.Swap subscription = Disposables.swap();
        if (subscriptions.putIfAbsent(entry.runId(), subscription) != null) {
            return;
        }
        subscription.update(Flux.defer(() -> agentRunClient.streamRunEvents(
                        entry.runId(), 0, entry.userId(), entry.orgId()))
                .doOnNext(event -> handleInteraction(entry, event))
                .filter(AgentRunClient.RunEvent::terminal)
                .next()
                .retryWhen(Retry.backoff(720, Duration.ofSeconds(2)).maxBackoff(Duration.ofMinutes(1))
                        .filter(AgentRunFailure::isRetryableMonitorFailure))
                .doOnNext(event -> finish(entry, event))
                .doFinally(signal -> subscriptions.remove(entry.runId(), subscription))
                .subscribe(ignored -> { }, error -> subscriptionFailed(entry, error)));
    }

    private void subscriptionFailed(MonitorEntry entry, Throwable error) {
        if (AgentRunFailure.isMissingUserKey(error) || AgentRunFailure.isNotFound(error)) {
            cleanup(entry.runId());
        }
        log.atWarn().addArgument(entry.runId()).addArgument(() -> error.getClass().getSimpleName())
                .log("[agent-run-monitor] stream failed: runId={} error={}");
    }

    private void finish(MonitorEntry entry, AgentRunClient.RunEvent event) {
        boolean completed = "run.completed".equals(event.event());
        Map<String, Object> data = AgentRunResult.eventData(event.data());
        if (completed && !AgentRunResult.validTerminal(data, "completed")) {
            throw new IllegalStateException("运行终态缺少答复正文");
        }
        if (entry.task()) {
            executeLogService.finish(entry.runId(), entry.orgId(), completed, terminalMessage(event.event(), data));
        }
        if (usageRecorder.recordByModelId(entry.runId(), entry.usageUserId(), entry.orgId(), entry.modelId(),
                completed, AgentRunResult.modelTokenUsage(data, completed))) {
            cleanup(entry.runId());
        }
    }

    /**
     * 后台任务没有交互式审批人，遇到待答或待确认一律停止，禁止替用户授权。
     */
    private void handleInteraction(MonitorEntry entry, AgentRunClient.RunEvent event) {
        if ("interaction.required".equals(event.event())) {
            log.atWarn().addArgument(entry::runId)
                    .log("[agent-run-monitor] interaction requires user input, cancelling: runId={}");
            cancel(entry);
        }
    }

    private void cancel(MonitorEntry entry) {
        try {
            agentRunClient.cancelRun(entry.runId(), entry.userId(), entry.orgId());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.atWarn().addArgument(entry::runId).log("[agent-run-monitor] cancellation interrupted: runId={}");
        } catch (IOException | RuntimeException e) {
            log.atError().setCause(e).addArgument(entry::runId)
                    .log("[agent-run-monitor] cancel failed: runId={}");
        }
    }

    private MonitorEntry read(String key) {
        try {
            String value = stringRedisTemplate.opsForValue().get(key);
            var entry = value == null ? null : JSON.parseObject(value, MonitorEntry.class);
            return entry != null && key.equals(key(entry.runId())) ? entry : null;
        } catch (RuntimeException e) {
            log.atWarn().addArgument(() -> e.getClass().getSimpleName())
                    .log("[agent-run-monitor] invalid state: error={}");
            return null;
        }
    }

    private void cleanup(String runId) {
        try {
            stringRedisTemplate.delete(key(runId));
        } catch (RuntimeException e) {
            log.warn("[agent-run-monitor] cleanup failed: runId={}", runId, e);
        }
    }

    /**
     * 早期 Redis 将模型 ID 存在 modelName 字段，保留序列化名称以支持重启恢复。
     */
    private record MonitorEntry(String runId, String userId, String orgId, @JsonProperty("modelName") String modelId,
                                String usageUserId, boolean task) {
    }
}
