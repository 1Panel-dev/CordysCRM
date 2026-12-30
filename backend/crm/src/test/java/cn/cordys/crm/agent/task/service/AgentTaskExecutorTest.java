package cn.cordys.crm.agent.task.service;

import cn.cordys.common.uid.IDGenerator;
import cn.cordys.crm.agent.client.AgentRunClient;
import cn.cordys.crm.agent.constants.AgentExecutionScene;
import cn.cordys.crm.agent.domain.AgentModel;
import cn.cordys.crm.agent.domain.AgentTask;
import cn.cordys.crm.agent.domain.AgentTaskExecuteLog;
import cn.cordys.crm.agent.service.AgentModelSelector;
import cn.cordys.crm.system.service.UserKeyService;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.http.HttpTimeoutException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.argThat;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AgentTaskExecutorTest {

    private final AgentTaskExecutor executor = new AgentTaskExecutor();
    private final AgentRunClient client = mock(AgentRunClient.class);
    private final AgentRunMonitor monitor = mock(AgentRunMonitor.class);
    @SuppressWarnings("unchecked")
    private final BaseMapper<AgentTaskExecuteLog> logs = mock(BaseMapper.class);
    private final AgentTask task = new AgentTask();

    @BeforeEach
    void setUp() {
        var models = mock(AgentModelSelector.class);
        var model = new AgentModel();
        model.setId("model");
        model.setEnable(true);
        when(models.selectSystemModel(AgentExecutionScene.GENERAL_TASK, "org", "model")).thenReturn(model);
        ReflectionTestUtils.setField(executor, "agentModelSelector", models);
        ReflectionTestUtils.setField(executor, "agentRunClient", client);
        ReflectionTestUtils.setField(executor, "agentRunMonitor", monitor);
        ReflectionTestUtils.setField(executor, "agentTaskExecuteLogMapper", logs);
        task.setOrganizationId("org");
        task.setCreateUser("creator");
        task.setUpdateUser("editor");
        task.setApplicableModel("model");
    }

    @ParameterizedTest
    @CsvSource({"editor, editor", ", creator"})
    void submissionAndMonitoringUseTheLastOperator(String editor, String operator) throws Exception {
        task.setUpdateUser(editor);
        var run = new AgentRunClient.RunStatus();
        run.setRunId("run");
        when(client.createBackgroundRun(any(), eq(operator), eq("org"))).thenReturn(run);

        execute();

        verify(monitor).watchTask("run", operator, "org", "model");
        verify(logs).insert(argThat(log -> "RUNNING".equals(log.getStatus()) && "run".equals(log.getRunId())));
    }

    @Test
    void missingOperatorCannotRunAsSystem() {
        task.setUpdateUser(" ");
        task.setCreateUser(null);
        execute();
        verifyNoInteractions(client, logs, monitor);
    }

    @Test
    void deletedKeyCannotTriggerCreatorFallbackOrRunningLog() {
        var keys = mock(UserKeyService.class);
        when(keys.getUserKeysInfo("editor")).thenReturn(List.of());
        var liveClient = new AgentRunClient();
        ReflectionTestUtils.setField(liveClient, "userKeyService", keys);
        ReflectionTestUtils.setField(executor, "agentRunClient", liveClient);

        execute();

        verify(keys).getUserKeysInfo("editor");
        verify(keys, never()).getUserKeysInfo("creator");
        verify(keys, never()).addUserKey(any());
        verifyNoInteractions(logs, monitor);
    }

    @Test
    void timeoutLeavesSubmissionUnresolvedWithoutResending() throws Exception {
        when(client.createBackgroundRun(any(), eq("editor"), eq("org"))).thenThrow(new HttpTimeoutException("timeout"));

        execute();

        verify(client).createBackgroundRun(any(), eq("editor"), eq("org"));
        verify(logs).insert(argThat(log -> "RUNNING".equals(log.getStatus()) && "".equals(log.getRunId())));
        verifyNoInteractions(monitor);
    }

    @Test
    void interruptedSubmissionRemainsUnresolvedAndRestoresInterrupt() throws Exception {
        when(client.createBackgroundRun(any(), eq("editor"), eq("org"))).thenThrow(new InterruptedException());

        try {
            execute();
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }

        verify(client).createBackgroundRun(any(), eq("editor"), eq("org"));
        verify(logs).insert(argThat(log -> "RUNNING".equals(log.getStatus()) && "".equals(log.getRunId())));
        verifyNoInteractions(monitor);
    }

    private void execute() {
        try (var ids = mockStatic(IDGenerator.class)) {
            ids.when(IDGenerator::nextStr).thenReturn("log");
            executor.execute(task, "reason");
        }
    }
}
