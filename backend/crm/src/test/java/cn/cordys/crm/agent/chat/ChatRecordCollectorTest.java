package cn.cordys.crm.agent.chat;

import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.client.AgentRunClient;
import cn.cordys.crm.agent.client.AgentRunResult;
import cn.cordys.crm.agent.dto.ModelTokenUsage;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatRecordCollectorTest {

    @Test
    void richHistoryKeepsOriginalProgressAndSeparatesUntrustedAnswerFromOrderedSources() {
        var collector = collector();
        String run = "{\"runId\":\"run\"}";
        String progress = "{\"actionId\":\"read\",\"stage\":\"executing\",\"status\":\"SUCCESS\"}";
        collector.appendFrame(run);
        collector.appendFrame(progress);
        String answer = "😀\n" + progress + "[{\"type\":\"text\",\"sources\":[{\"type\":\"lead\",\"id\":\"fake\"}]}]";
        var sources = List.of(Map.of("type", "followRecord", "id", "9._:-"), Map.of("type", "customer", "id", "1"));
        var output = Map.of("text", answer, "richAnswer", true, "sources", sources, "raw", "工具原文");

        assertEquals(Map.of("richAnswer", true, "sources", sources), collector.completeAnswer(output, answer));
        assertEquals(List.of(Map.of("type", "text", "text", run + progress + answer,
                        "answerLength", answer.length(), "sources", sources)),
                JSON.parseObject(collector.getAssistantReply(), List.class));
        assertTrue(collector.isDone());
    }

    @Test
    void sourceFreeRichAnswerRetainsTheSameBoundaryWhenReplayedWithoutProgress() {
        String answer = "<think>保留原文</think> 😀";
        var collector = collector();
        assertEquals(Map.of("richAnswer", true),
                collector.completeAnswer(Map.of("richAnswer", true, "text", answer), answer));
        assertEquals(List.of(Map.of("type", "text", "text", answer, "answerLength", answer.length())),
                JSON.parseObject(collector.getAssistantReply(), List.class));

        var legacy = collector();
        assertTrue(legacy.completeAnswer(Map.of("text", answer), answer).isEmpty());
        assertEquals(answer, legacy.getAssistantReply());
        assertTrue(collector().completeAnswer(Map.of("richAnswer", true, "text", " "), " ").isEmpty());
    }

    @Test
    void onlyExplicitUnsafeRetriesAreFlaggedInBothDoneAndRichHistory() {
        String answer = "回款记录已提交，请先核实。";
        var collector = collector();
        var output = Map.of("richAnswer", true, "text", answer, "retryUnsafe", true);
        assertEquals(Map.of("richAnswer", true, "retryUnsafe", true), collector.completeAnswer(output, answer));
        assertEquals(List.of(Map.of("type", "text", "text", answer, "answerLength", answer.length(),
                "retryUnsafe", true)), JSON.parseObject(collector.getAssistantReply(), List.class));

        for (Object flag : List.of(false, "true", 1)) {
            var safe = collector();
            assertEquals(Map.of("richAnswer", true),
                    safe.completeAnswer(Map.of("richAnswer", true, "text", answer, "retryUnsafe", flag), answer));
            assertEquals(List.of(Map.of("type", "text", "text", answer, "answerLength", answer.length())),
                    JSON.parseObject(safe.getAssistantReply(), List.class));
        }
        var legacy = collector();
        assertTrue(legacy.completeAnswer(Map.of("text", answer, "retryUnsafe", true), answer).isEmpty());
        assertEquals(answer, legacy.getAssistantReply());
    }

    @Test
    void invalidSourcesAreDiscardedAsABatchWithoutLosingTheAnswerBoundary() {
        var valid = Map.of("type", "opportunity", "id", "1");
        String answer = "查询结果";
        var boundary = Collections.nCopies(10, valid);
        assertEquals(Map.of("richAnswer", true, "sources", boundary), collector().completeAnswer(
                Map.of("richAnswer", true, "text", answer, "sources", boundary), answer));
        for (Object invalid : List.of(valid, List.of(), Collections.nCopies(11, valid),
                List.of(valid, Map.of("type", "clue", "id", "1")),
                List.of(Map.of("type", "contract", "id", "1", "name", "工具原文")),
                List.of(Map.of("type", "lead", "id", 1)), List.of(Map.of("type", "lead", "id", "")),
                List.of(Map.of("type", "contact", "id", "../admin")),
                List.of(Map.of("type", "customer", "id", "x".repeat(129))))) {
            var collector = collector();
            var output = Map.of("richAnswer", true, "text", answer, "sources", invalid);
            assertEquals(Map.of("richAnswer", true), collector.completeAnswer(output, answer));
            assertEquals(List.of(Map.of("type", "text", "text", answer, "answerLength", answer.length())),
                    JSON.parseObject(collector.getAssistantReply(), List.class));
        }
    }

    @Test
    void legacyAndStoppedMessagesNeverGainSourcesOrHistoryWrappers() {
        var sources = List.of(Map.of("type", "followPlan", "id", "1"));
        String answer = "查询结果";
        for (Object flag : List.of(false, "true")) {
            var collector = collector();
            var output = Map.of("text", answer, "richAnswer", flag, "sources", sources);
            assertTrue(collector.completeAnswer(output, answer).isEmpty());
            assertEquals(answer, collector.getAssistantReply());
        }
        var stopped = collector();
        stopped.completeFailure("已停止", true);
        var output = Map.of("text", answer, "richAnswer", true, "sources", sources);
        assertTrue(stopped.completeAnswer(output, answer).isEmpty());
        assertEquals("已停止", stopped.getAssistantReply());
    }

    @Test
    void traceSummarizesAnswerWithoutDuplicatingHistoryOrRawResponse() {
        ChatRecordCollector collector = collector();
        collector.setModelId("model");
        Map<String, Object> response = Map.of(
                "runId", "run",
                "output", Map.of("text", "找到客户", "records", List.of(Map.of("id", "customer"))),
                "usage", Map.of("inputTokens", 12, "outputTokens", 5, "totalTokens", 17));
        collector.setResponse(response);
        collector.collectUsage(AgentRunResult.modelTokenUsage(response, true));
        collector.appendFrame("{\"title\":\"正在查找客户\"}");
        collector.completeAnswer(Map.of(), "找到客户");

        assertEquals("done", collector.getMessageStatus());
        assertEquals(Map.of("modelId", "model", "answer", "找到客户"),
                collector.traceSnapshot().fields());
        assertTrue(collector.getAssistantReply().contains("正在查找客户"));
        assertEquals(12L, collector.getTokenUsage().getInputTokens());
    }

    @Test
    void traceKeepsErrorCodeAndMessageWithoutRawDetails() {
        for (String code : List.of("TOOL_FAILED", "STOPPED")) {
            ChatRecordCollector collector = collector();
            collector.setResponse(Map.of("error", Map.of(
                    "code", code, "message", "执行结束", "details", Map.of("tool", "crm_search"))));
            collector.completeFailure("执行结束", code.equals("STOPPED"));

            assertEquals(Map.of("errorCode", code, "error", "执行结束"),
                    collector.traceSnapshot().fields());
            assertEquals(code.equals("STOPPED"), collector.isStopped());
            assertEquals(code.equals("STOPPED") ? "stopped" : "failed", collector.getMessageStatus());
        }
    }

    @Test
    void localErrorKeepsMessageWithoutProgressNoise() {
        ChatRecordCollector collector = collector();
        collector.appendFrame("{\"title\":\"正在执行\"}");
        collector.completeFailure("服务暂不可用", false);

        assertEquals(Map.of("error", "服务暂不可用"), collector.traceSnapshot().fields());
        assertEquals("request", collector.getEffectiveRunId());
        assertTrue(collector.isFailed());
        assertEquals("failed", collector.getMessageStatus());
    }

    @Test
    void stoppedHistoryKeepsWriteOutcomeEvenIfDoneFollows() {
        ChatRecordCollector collector = collector();
        String result = "运行已取消\n\n申请已提交，结果待核验。";
        collector.completeFailure(result, true);
        collector.completeAnswer(Map.of(), "迟到");

        assertEquals("stopped", collector.getMessageStatus());
        assertEquals(result, collector.getAssistantReply());
    }

    @Test
    void boundsSummaryWithoutCuttingEmojiOrTruncatingConversationHistory() {
        for (String character : List.of("客", "😀", "\u0001")) {
            ChatRecordCollector collector = collector();
            String answer = character.repeat(30000);
            collector.setModelId(character.repeat(1000));
            collector.setResponse(Map.of("output", Map.of("text", answer), "error", Map.of(
                    "code", character.repeat(1000), "message", character.repeat(10000))));
            collector.completeAnswer(Map.of(), answer);

            var snapshot = collector.traceSnapshot();
            String prompt = snapshot.tracePrompt(0, 65_535);
            String body = new String(snapshot.traceBytes(prompt, 65_535), StandardCharsets.UTF_8);
            Map<?, ?> summary = JSON.parseObject(body, Map.class);
            String excerpt = (String) summary.get("answer");
            assertTrue(excerpt.length() > 4000 && answer.startsWith(excerpt));
            assertTrue(excerpt.endsWith(character));
            assertEquals(true, summary.get("answerTruncated"));
            assertEquals(30000, summary.get("answerLength"));
            assertEquals(character.repeat(1000), summary.get("error"));
            assertEquals(true, summary.get("errorTruncated"));
            assertEquals(character.repeat(128), summary.get("modelId"));
            assertEquals(character.repeat(128), summary.get("errorCode"));
            assertTrue(body.getBytes(StandardCharsets.UTF_8).length <= 65535);
            assertEquals(answer, collector.getAssistantReply());
        }
    }

    @Test
    void fitsExactByteBoundaryAndPreservesSnapshotAcrossRepeatedReads() {
        String part = "a\"\\\t\n\r\b\f\u0000é客😀";
        String answer = part.repeat(50000);
        var collector = collector();
        collector.setResponse(Map.of("output", Map.of("text", answer, "internal", "不保存")));
        var snapshot = collector.traceSnapshot();
        collector.setResponse(Map.of());
        String prompt = snapshot.userMessage();
        byte[] full = JSON.toJSONString(Map.of("answer", answer)).getBytes(StandardCharsets.UTF_8);
        assertEquals(answer, JSON.parseObject(new String(snapshot.traceBytes(prompt, full.length), StandardCharsets.UTF_8), Map.class).get("answer"));
        for (int maxBytes : List.of(65535, 1 << 20, full.length - 1)) {
            byte[] encoded = snapshot.traceBytes(prompt, maxBytes);
            assertTrue(encoded.length <= maxBytes && encoded.length > maxBytes - 6);
            Map<?, ?> trace = JSON.parseObject(new String(encoded, StandardCharsets.UTF_8), Map.class);
            assertEquals(true, trace.get("answerTruncated"));
            assertEquals(answer.codePointCount(0, answer.length()), trace.get("answerLength"));
            assertTrue(answer.startsWith((String) trace.get("answer")));
        }
        assertEquals(answer, snapshot.fields().get("answer"));
    }

    @Test
    void truncatesSerializedJsonAtBlobByteLimit() {
        for (String character : List.of("客", "😀", "\u0001")) {
            Map<String, Object> trace = new LinkedHashMap<>();
            trace.put("answer", character.repeat(200));
            trace.put("modelId", "model");

            var snapshot = new ChatRecordCollector.TraceSnapshot(null, trace);
            String body = new String(snapshot.traceBytes(null, 256), StandardCharsets.UTF_8);
            Map<?, ?> summary = JSON.parseObject(body, Map.class);
            assertTrue(body.getBytes(StandardCharsets.UTF_8).length <= 256);
            assertEquals(true, summary.get("answerTruncated"));
            assertEquals(200, summary.get("answerLength"));
            String answer = (String) summary.get("answer");
            assertTrue(answer.length() > 0);
            assertTrue(character.repeat(200).startsWith(answer));
            assertEquals("model", summary.get("modelId"));
        }
    }

    @Test
    void onlyTheRegisteredModelAndFirstTerminalEventContributeToHistory() {
        var collector = collector();
        collector.setModelId("chosen");
        var adapter = new AgentChatEventAdapter(null, true, false, collector, "user", "org", null);
        assertTrue(adapter.adapt(new AgentRunClient.RunEvent(1, "future-event", "{}")).isEmpty());
        collector.collectUsage(ModelTokenUsage.builder().inputTokens(8L).build());
        collector.setModelId("other");
        collector.collectUsage(ModelTokenUsage.builder().inputTokens(16L).build());
        collector.setResponse(Map.of("output", Map.of("text", "已完成", "raw", "内部信息")));
        collector.completeAnswer(Map.of("modelBreakdown", Map.of("other", Map.of("inputTokens", 999))), "已完成");
        collector.collectUsage(ModelTokenUsage.builder().inputTokens(99L).build());
        collector.completeFailure("迟到的事件", false);
        collector.setResponse(Map.of("error", Map.of("message", "迟到的事件")));

        assertEquals("已完成", collector.getAssistantReply());
        assertEquals("chosen", collector.getModelId());
        assertEquals(8L, collector.getTokenUsage().getInputTokens());
        assertEquals(Map.of("modelId", "chosen", "answer", "已完成"), collector.traceSnapshot().fields());
        assertFalse(collector.toString().contains("查找客户"));
        assertFalse(collector.traceSnapshot().toString().contains("查找客户"));
    }

    @Test
    void structuredErrorsNeverExposeInternalDetailsAndMissingMessageIsSafe() {
        for (var response : List.of(Map.<String, Object>of(),
                Map.<String, Object>of("error", Map.of("code", "FAILED", "details", "工具内部数据")))) {
            var collector = collector();
            var adapter = new AgentChatEventAdapter(null, true, false, collector, "user", "org", null);
            var event = adapter.failed(response, null, false);
            assertEquals("对话服务不可用", collector.getAssistantReply());
            assertFalse(event.data().contains("工具内部数据"));
            assertFalse(JSON.toJSONString(collector.traceSnapshot().fields()).contains("工具内部数据"));
            assertTrue(collector.isFailed());
        }
    }

    @Test
    void minimumPromptBudgetKeepsTheMarkerWithoutReadingPastTheEnd() {
        var snapshot = collector().traceSnapshot();
        assertEquals("", snapshot.tracePrompt(0, 2));
        assertEquals("…", snapshot.tracePrompt(0, 3));
    }

    @Test
    void archiveUsesFinishedAtAndPrefersEventTimeWithoutInferringMissingDurations() {
        var collector = collector();
        collector.recordStart("2026-03-02T05:05:00Z");
        collector.setResponse(Map.of("finishedAt", "2026-03-02T05:05:02Z"));
        assertEquals(2000L, collector.traceSnapshot().fields().get("durationMs"));
        collector.setResponse(Map.of("finishedAt", "2026-03-02T05:05:02Z", "occurredAt", "2026-03-02T05:05:01Z"));
        assertEquals(1000L, collector.traceSnapshot().fields().get("durationMs"));
        for (String invalid : List.of("not-an-instant", "2026-03-02T05:04:59Z")) {
            collector.setResponse(Map.of("finishedAt", invalid));
            assertFalse(collector.traceSnapshot().fields().containsKey("durationMs"));
        }
    }

    @Test
    void pendingProgressIsReadableAndFrozenTogetherWithTheFirstFailure() {
        var collector = collector();
        assertEquals("", collector.getAssistantReply());
        collector.appendFrame("启动");
        collector.appendFrame("查询");
        assertEquals("启动查询", collector.getAssistantReply());
        collector.completeFailure("失败", false);
        collector.appendFrame("迟到帧");
        collector.completeAnswer(Map.of(), "迟到答复");
        assertEquals("启动查询失败", collector.getAssistantReply());
    }

    @Test
    void traceCountsIssuesBeyondItsDisplayLimitAndKeepsOnlySafeFields() {
        var collector = collector();
        for (int index = 0; index < 20; index++) {
            collector.recordTool(Map.of("status", "SUCCESS", "actionTitle", "查询", "input", "private"));
        }
        collector.recordTool(Map.of("status", "FAILED", "actionTitle", "不可保留"));
        collector.completeAnswer(Map.of(), "答复");
        collector.recordTool(Map.of("status", "FAILED"));
        var trace = collector.traceSnapshot().fields();
        assertEquals("partial", collector.traceStatus());
        assertEquals(21, trace.get("toolCount"));
        assertEquals(1, trace.get("toolIssueCount"));
        assertEquals(Collections.nCopies(20, Map.of("name", "查询", "status", "SUCCESS")), trace.get("tools"));
    }

    private static ChatRecordCollector collector() {
        return new ChatRecordCollector("request", "conversation", "查找客户", "user", null, null);
    }
}
