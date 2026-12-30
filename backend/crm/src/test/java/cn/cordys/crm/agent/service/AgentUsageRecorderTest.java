package cn.cordys.crm.agent.service;

import cn.cordys.crm.agent.domain.AgentModelUsage;
import cn.cordys.crm.agent.dto.ModelTokenUsage;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AgentUsageRecorderTest {

    @Mock
    private BaseMapper<AgentModelUsage> mapper;
    private final List<AgentModelUsage> saved = new ArrayList<>();
    @InjectMocks
    private AgentUsageRecorder recorder;

    @BeforeEach
    void setup() {
        when(mapper.insert(any())).thenAnswer(invocation -> {
            saved.add(invocation.getArgument(0));
            return 1;
        });
    }

    @Test
    void replayKeyIsScopedToTheRunUserOrganizationAndModel() {
        recorder.recordByModelId("run", "user", "org", "model", true, null);
        recorder.recordByModelId("run", "user", "org", "model", false, null);
        recorder.recordByModelId("run", "other", "org", "model", true, null);
        recorder.recordByModelId("run", "user", "other", "model", true, null);
        recorder.recordByModelId("run", "user", "org", "other", true, null);
        assertEquals(saved.getFirst().getId(), saved.get(1).getId());
        assertEquals(4L, saved.stream().map(AgentModelUsage::getId).distinct().count());
    }

    @Test
    void usesTheSelectedModelIdAndReportedTokenMetrics() {
        var metrics = ModelTokenUsage.builder().inputTokens(2L).outputTokens(3L).callCount(2L)
                .successCount(1L).failureCount(1L).fallbackCount(1L).totalLatencyMs(900L).build();
        recorder.recordByModelId("run", "user", "org", "actual", true, metrics);
        assertEquals(1, saved.size());
        var usage = saved.getFirst();
        assertEquals(31, usage.getId().length());
        assertEquals(List.of("run", "user", "org", "actual"),
                List.of(usage.getRunId(), usage.getUserId(), usage.getOrganizationId(), usage.getModelId()));
        assertEquals(List.of(2L, 3L, 5L, 2L, 1L, 1L, 1L, 900L), List.of(
                usage.getInputTokens(), usage.getOutputTokens(), usage.getTotalTokens(), usage.getCallCount(),
                usage.getSuccessCount(), usage.getFailureCount(), usage.getFallbackCount(), usage.getTotalLatencyMs()));
    }

    @Test
    void requiresAllIdentityFieldsAndKeepsLegacyCountersWithoutMetrics() {
        recorder.recordByModelId("run-1", "user", "org", "one", true, null);
        recorder.recordByModelId("run-2", "user", "org", "two", false, null);
        recorder.recordByModelId("run-3", "user", "", "ignored", true, null);
        recorder.recordByModelId("run-4", "", "org", "ignored", true, null);
        recorder.recordByModelId("run-5", "user", "org", " ", true, null);
        recorder.recordByModelId(null, "user", "org", "ignored", true, null);
        assertEquals(List.of("one", "two"), saved.stream().map(AgentModelUsage::getModelId).toList());
        assertNotEquals(saved.getFirst().getId(), saved.getLast().getId());
        assertEquals(1L, saved.getFirst().getSuccessCount());
        assertEquals(1L, saved.getLast().getFailureCount());
    }
}
