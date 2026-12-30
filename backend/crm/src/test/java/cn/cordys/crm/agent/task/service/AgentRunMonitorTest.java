package cn.cordys.crm.agent.task.service;

import cn.cordys.crm.agent.client.AgentRunClient;
import cn.cordys.crm.agent.client.AgentRunClient.RunEvent;
import cn.cordys.crm.agent.dto.AgentConfirmRequest;
import cn.cordys.crm.agent.dto.AgentConfirmResponse;
import cn.cordys.crm.agent.service.AgentUsageRecorder;
import cn.cordys.crm.system.service.UserKeyService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AgentRunMonitorTest {

    private final AgentRunClient client = mock(AgentRunClient.class);
    private final AgentTaskExecuteLogService logs = mock(AgentTaskExecuteLogService.class);
    private final AgentUsageRecorder usage = mock(AgentUsageRecorder.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class, RETURNS_DEEP_STUBS);
    private final AgentRunMonitor monitor = new AgentRunMonitor(client, logs, usage, redis);

    @ParameterizedTest
    @ValueSource(ints = {401, 403, 404})
    void permanentRefusalReleasesSubscriptionWithoutSchedulingRetries(int status) {
        var refusal = new AgentRunClient() {
            IOException rejection() {
                return statusException(status, "");
            }
        };
        when(client.streamRunEvents("run", 0, "user", "org")).thenReturn(Flux.error(refusal.rejection()));
        try {
            monitor.watchTask("run", "user", "org", "model");
            monitor.watchTask("run", "user", "org", "model");
            verify(client, times(2)).streamRunEvents("run", 0, "user", "org");
            verifyNoInteractions(usage, logs);
        } finally {
            monitor.stop();
        }
    }

    @Test
    void damagedSuccessDoesNotCompleteTaskOrDiscardRecoveryState() {
        when(client.streamRunEvents("run", 0, "user", "org"))
                .thenReturn(Flux.just(new RunEvent(1, "run.completed", "{}")));
        monitor.watchTask("run", "user", "org", "model");
        verifyNoInteractions(usage, logs);
        verify(redis, never()).delete("agent:run-monitor:run");
    }

    @Test
    void recoveryStateIsRemovedOnlyAfterUsageWasStored() {
        when(client.streamRunEvents("run", 0, "user", "org"))
                .thenReturn(Flux.just(new RunEvent(1, "run.completed", "{\"output\":{\"text\":\"done\"}}")));
        when(usage.recordByModelId("run", "user", "org", "model", true, null)).thenReturn(false, true);
        monitor.watchUsage("run", "user", "org", "model", "user");
        verify(redis, never()).delete("agent:run-monitor:run");
        monitor.watchUsage("run", "user", "org", "model", "user");
        verify(redis).delete("agent:run-monitor:run");
    }

    @Test
    @SuppressWarnings("unchecked")
    void recoveryStopsImmediatelyWhenTheLastKeyWasDeleted() {
        var keys = mock(UserKeyService.class);
        String key = "agent:run-monitor:run";
        var redis = mock(StringRedisTemplate.class);
        Cursor<String> cursor = mock(Cursor.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.scan(any(ScanOptions.class))).thenReturn(cursor);
        when(cursor.hasNext()).thenReturn(true, false);
        when(cursor.next()).thenReturn(key);
        when(redis.opsForValue()).thenReturn(values);
        when(values.get(key)).thenReturn("""
                {"runId":"run","userId":"owner","orgId":"org","task":true}
                """);
        when(keys.getUserKeysInfo("owner")).thenReturn(List.of());
        var runClient = new AgentRunClient();
        ReflectionTestUtils.setField(runClient, "userKeyService", keys);
        ReflectionTestUtils.setField(runClient, "callTimeout", Duration.ofSeconds(5));
        ReflectionTestUtils.setField(runClient, "normalizedBaseUrl", "http://127.0.0.1");
        var recovery = new AgentRunMonitor(runClient, null, null, redis);
        try {
            recovery.recover();
            verify(redis, timeout(5000)).delete(key);
            verify(keys).getUserKeysInfo("owner");
            verify(keys, never()).addUserKey(any());
        } finally {
            recovery.stop();
        }
    }

    @Test
    void unattendedMonitorCannotApproveAnInteraction() {
        var stops = new AtomicInteger();
        var runClient = new AgentRunClient() {
            @Override
            public Flux<RunEvent> streamRunEvents(String id, long seq, String user, String org) {
                return Flux.just(new RunEvent(1, "interaction.required",
                        "{\"interaction\":{\"type\":\"confirmation\",\"interactionId\":\"dialog\"}}"))
                        .concatWith(Flux.never());
            }

            @Override
            public void cancelRun(String id, String user, String org) {
                stops.incrementAndGet();
            }

            @Override
            public AgentConfirmResponse respondToInteraction(String id, AgentConfirmRequest request,
                    String user, String org) {
                throw new AssertionError("禁止代替用户确认");
            }
        };
        var background = new AgentRunMonitor(runClient, logs, usage, redis);
        try {
            background.watchTask("run", "user", "org", "model");
            assertEquals(1, stops.get());
        } finally {
            background.stop();
        }
    }
}
