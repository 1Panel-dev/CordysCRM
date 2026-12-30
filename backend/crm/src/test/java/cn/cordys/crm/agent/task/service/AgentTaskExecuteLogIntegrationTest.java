package cn.cordys.crm.agent.task.service;

import cn.cordys.crm.agent.client.AgentRunClient;
import cn.cordys.crm.agent.mapper.ExtAgentTaskExecuteLogMapper;
import cn.cordys.crm.agent.service.AgentUsageRecorder;
import cn.cordys.crm.base.BaseTest;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import reactor.core.publisher.Flux;

import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AgentTaskExecuteLogIntegrationTest extends BaseTest {

    @Resource
    private AgentTaskExecuteLogService logs;
    @Resource
    private ExtAgentTaskExecuteLogMapper mapper;
    @Resource
    private JdbcTemplate jdbc;

    @Resource
    private AgentUsageRecorder recorder;

    @Test
    void simultaneousTerminalDeliveriesPersistOneUsageRecord() throws Exception {
        String run = id();
        var start = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(2)) {
            Callable<Boolean> deliver = () -> {
                assertTrue(start.await(10, TimeUnit.SECONDS));
                return recorder.recordByModelId(run, "SYSTEM", DEFAULT_ORGANIZATION_ID, "model", true, null);
            };
            var first = workers.submit(deliver);
            var second = workers.submit(deliver);
            start.countDown();
            assertTrue(first.get(10, TimeUnit.SECONDS));
            assertTrue(second.get(10, TimeUnit.SECONDS));
            assertEquals(1L, jdbc.queryForObject(
                    "SELECT COUNT(*) FROM agent_model_usage WHERE run_id = ?", Long.class, run));
        } finally {
            jdbc.update("DELETE FROM agent_model_usage WHERE run_id = ?", run);
        }
    }

    @ParameterizedTest
    @CsvSource({
            "run.completed, '{\"output\":{\"text\":\"已归档\"}}', COMPLETED, 已归档",
            "run.failed, '{\"error\":{\"message\":\"模型不可用\"}}', STOPPED, 模型不可用",
            "run.cancelled, '{\"error\":{\"message\":\"用户取消\"}}', STOPPED, 用户取消",
            "run.failed, '{}', STOPPED, 任务执行失败",
            "run.cancelled, '{}', STOPPED, 任务已取消"
    })
    void onlyMatchingRunningRowsReceiveTheFirstTerminalEvent(String event, String data, String status, String result) {
        String taskId = id();
        String runId = id();
        var client = mock(AgentRunClient.class);
        when(client.streamRunEvents(runId, 0, "admin", DEFAULT_ORGANIZATION_ID))
                .thenReturn(Flux.just(new AgentRunClient.RunEvent(1, event, data)));
        var monitor = new AgentRunMonitor(client, logs, mock(AgentUsageRecorder.class),
                mock(StringRedisTemplate.class, RETURNS_DEEP_STUBS));
        try {
            String running = insert(taskId, runId, DEFAULT_ORGANIZATION_ID);
            String stopped = insert(taskId, runId, DEFAULT_ORGANIZATION_ID);
            String foreign = insert(taskId, runId, "other");
            String unresolved = insert(taskId, "", DEFAULT_ORGANIZATION_ID);
            assertEquals(1, mapper.stopRunning(stopped, DEFAULT_ORGANIZATION_ID));

            monitor.watchTask(runId, "admin", DEFAULT_ORGANIZATION_ID, "model");
            logs.finish(runId, DEFAULT_ORGANIZATION_ID, true, "重复回调");
            logs.finish("", DEFAULT_ORGANIZATION_ID, true, "缺少运行编号");

            assertEquals(status + "|" + result, state(running));
            assertEquals("STOPPED|原记录", state(stopped));
            assertEquals("RUNNING|原记录", state(foreign));
            assertEquals("RUNNING|原记录", state(unresolved));
            assertEquals(0, mapper.stopRunning(running, DEFAULT_ORGANIZATION_ID));
        } finally {
            monitor.stop();
            jdbc.update("DELETE FROM agent_task_execute_log WHERE task_id = ?", taskId);
        }
    }

    private String insert(String taskId, String runId, String orgId) {
        String id = id();
        jdbc.update("""
                INSERT INTO agent_task_execute_log
                    (id, task_id, task_name, organization_id, run_id, execute_time, execute_reason, status, result)
                VALUES (?, ?, '测试', ?, ?, 1, '测试', 'RUNNING', '原记录')
                """, id, taskId, orgId, runId);
        return id;
    }

    private String state(String id) {
        return jdbc.queryForObject("SELECT CONCAT(status, '|', result) FROM agent_task_execute_log WHERE id = ?",
                String.class, id);
    }

    private static String id() {
        return UUID.randomUUID().toString().replace("-", "");
    }
}
