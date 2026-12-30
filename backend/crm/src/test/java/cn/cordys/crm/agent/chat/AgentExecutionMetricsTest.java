package cn.cordys.crm.agent.chat;

import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.client.AgentRunResult;
import cn.cordys.crm.agent.dto.ModelTokenUsage;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 模型与工具统计按单次运行隔离，不从运行终态推断真实模型调用结果。
 */
class AgentExecutionMetricsTest {

    @Test
    void failedRunCanHaveSuccessfulModelCalls() {
        ModelTokenUsage usage = AgentRunResult.modelTokenUsage(Map.of("usage", Map.of(
                "inputTokens", 18, "outputTokens", 7, "callCount", 4,
                "failureCount", 1, "totalLatencyMs", 2312)), false);
        assertEquals(4L, usage.getCallCount());
        assertEquals(3L, usage.getSuccessCount());
        assertEquals(1L, usage.getFailureCount());
        assertEquals(2312L, usage.getTotalLatencyMs());
        assertEquals(18L, usage.getInputTokens());
        assertEquals(7L, usage.getOutputTokens());
        assertNull(AgentRunResult.modelTokenUsage(Map.of(), true));
    }

    @Test
    void respectsZeroCallsAndKeepsLegacyTokenAccounting() {
        ModelTokenUsage empty = AgentRunResult.modelTokenUsage(Map.of("usage", Map.of(
                "callCount", 0, "failureCount", 0, "totalLatencyMs", 0)), false);
        assertEquals(0L, empty.getCallCount());
        assertEquals(0L, empty.getFailureCount());
        ModelTokenUsage legacy = AgentRunResult.modelTokenUsage(
                Map.of("usage", Map.of("inputTokens", 1, "outputTokens", 2)), true);
        assertEquals(1L, legacy.getCallCount());
        assertEquals(0L, legacy.getTotalLatencyMs());
    }

    @Test
    void longPromptsFitTraceColumnsWithoutSplittingUnicodeOrChangingHistory() {
        String prompt = "客".repeat(251) + "😀".repeat(20000);
        var collector = new ChatRecordCollector("r", "c", prompt, "u", null, null);
        assertEquals(prompt, collector.getUserMessage());
        assertEquals("客".repeat(251) + "😀...", AgentConversationService.messageTitle(prompt));
        String saved = collector.traceSnapshot().tracePrompt(0, 65535);
        assertTrue(saved.getBytes(StandardCharsets.UTF_8).length <= 65535);
        assertTrue(saved.startsWith("客".repeat(251)) && saved.endsWith("😀"));
        assertTrue(saved.contains("…") && !saved.contains("�"));
        assertEquals(prompt, collector.traceSnapshot().tracePrompt(0, 1048576));
        byte[] summary = collector.traceSnapshot().traceBytes(saved, 65535);
        var trace = JSON.parseObject(new String(summary, StandardCharsets.UTF_8), Map.class);
        assertEquals(true, trace.get("promptTruncated"));
    }

    @Test
    void statusDistinguishesPartialToolsCancellationAndMissingTerminal() {
        var collector = new ChatRecordCollector("r", "c", "问题", "u", null, null);
        collector.setRunId("run");
        assertEquals("failed", collector.traceStatus());
        assertEquals("STREAM_ENDED", collector.traceSnapshot().fields().get("errorCode"));
        for (int i = 0; i < 20; i++) {
            collector.recordTool(Map.of("status", "SUCCESS", "actionTitle", "读取"));
        }
        collector.recordTool(Map.of("status", "PARTIAL", "actionTitle", "检查"));
        collector.completeAnswer(Map.of(), "回答");
        assertEquals("partial", collector.traceStatus());
        assertEquals(1, collector.traceSnapshot().fields().get("toolIssueCount"));
        var cancelled = new ChatRecordCollector("r", "c", "", "u", null, null);
        cancelled.completeFailure("已停止", true);
        assertEquals("cancelled", cancelled.traceStatus());
    }

    @Test
    void traceContainsOnlyBoundedPublicToolMetadataAndServerTiming() {
        var collector = new ChatRecordCollector("r", "c", "问题", "u", null, null);
        collector.recordStart("2026-10-01T11:22:33Z");
        collector.setResponse(Map.of("occurredAt", "2026-10-01T11:22:35.012Z"));
        for (int i = 0; i < 100; i++) {
            collector.recordTool(Map.of("actionTitle", "查询客户", "status", "SUCCESS",
                    "durationMs", 0, "details", "工具输入和返回值"));
        }
        Map<?, ?> trace = collector.traceSnapshot().fields();
        assertEquals(2012L, trace.get("durationMs"));
        assertEquals(100, trace.get("toolCount"));
        List<?> tools = (List<?>) trace.get("tools");
        assertEquals(20, tools.size());
        assertEquals(Map.of("name", "查询客户", "status", "SUCCESS", "durationMs", 0L), tools.getFirst());
        collector.recordStart("invalid");
        assertNull(collector.traceSnapshot().fields().get("durationMs"));
    }
}
