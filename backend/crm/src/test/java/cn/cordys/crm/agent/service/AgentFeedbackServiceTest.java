package cn.cordys.crm.agent.service;

import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.constants.AgentFeedbackReason;
import cn.cordys.crm.agent.dto.AgentFeedbackQueryRequest;
import cn.cordys.crm.agent.mapper.ExtAgentFeedbackMapper;
import cn.cordys.crm.agent.mapper.ExtAgentFeedbackMapper.ReasonCount;
import cn.cordys.crm.agent.mapper.ExtAgentFeedbackMapper.Turn;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AgentFeedbackServiceTest {

    @Test
    void countsDistinctMessagesAndIncludesUntaggedLegacyFeedback() {
        var mapper = mock(ExtAgentFeedbackMapper.class);
        var request = new AgentFeedbackQueryRequest();
        when(mapper.stats(request, "org")).thenReturn(List.of(
                new ReasonCount("CODE,CODE_FORMAT", 3L), new ReasonCount("CODE", 2L), new ReasonCount(null, 1L)));

        var stats = new AgentFeedbackService(mapper).stats(request, "org");

        assertEquals(6L, stats.total());
        assertEquals(5L, stats.counts().get(AgentFeedbackReason.CODE));
        assertEquals(3L, stats.counts().get(AgentFeedbackReason.CODE_FORMAT));
        assertEquals(0L, stats.counts().get(AgentFeedbackReason.OTHER));
    }

    @Test
    void returnsOnlyTheTextOfTheRatedTurn() {
        var mapper = mock(ExtAgentFeedbackMapper.class);
        String question = """
                [{"type":"text","text":"[[工具:ID]]问题"},{"type":"file","fileId":"private"},
                 {"type":"context","context":{"id":"internal"}}]
                """;
        String answer = "答复😀";
        String raw = JSON.toJSONString(List.of(Map.of("type", "text", "text", "进度信息" + answer,
                "answerLength", answer.length(), "sources", List.of(Map.of("id", "private")))));
        when(mapper.detail("rated", "org")).thenReturn(new Turn(question, raw));

        var detail = new AgentFeedbackService(mapper).getDetail("rated", "org");

        assertEquals("问题", detail.question());
        assertEquals(answer, detail.answer());
        assertTrue(detail.progress().isEmpty());
    }

    @Test
    void exposesOnlyOrderedPublicToolFramesBeforeTheRichAnswerBoundary() {
        String start = toolFrame(2, "RUNNING");
        String finish = toolFrame(4, "PENDING");
        String prefix = "{\"runId\":\"r\",\"conversationId\":\"c\"}" + start
                + toolFrame(3, "SUCCESS").replace("executing", "thinking")
                + finish + finish + toolFrame(1, "FAILED");
        String answer = "答复😀" + toolFrame(5, "SUCCESS");
        var detail = AgentFeedbackText.extract(new Turn("问题", richAnswer(prefix, answer)));

        assertEquals(answer, detail.answer());
        assertEquals(2, detail.progress().size());
        var first = detail.progress().getFirst();
        assertEquals(2L, first.sequence());
        assertEquals("RUNNING", first.status());
        assertEquals("核验本周回款", first.details().input());
        assertNull(first.details().output());
        assertNull(first.durationMs());
        var last = detail.progress().getLast();
        assertEquals(4L, last.sequence());
        assertEquals("PENDING", last.status());
        assertEquals("等待审核", last.details().output());
        assertEquals(27L, last.durationMs());
        assertFalse(JSON.toJSONString(detail.progress()).contains("内部"));
    }

    @Test
    void malformedOrLegacyMessagesCannotSupplyFeedbackProgress() {
        String frame = toolFrame(1, "SUCCESS");
        for (String raw : List.of(frame + "正文", richAnswer(frame + "损坏", "正文"),
                richAnswer(frame.replace("\"schemaVersion\":2", "\"schemaVersion\":1"), "正文"),
                richAnswer(toolFrame(0, "SUCCESS"), "正文"), richAnswer(toolFrame(1, "INVALID"), "正文"),
                richAnswer(frame.replace("查询回款", "查\u200B询回款"), "正文"),
                richAnswer(frame.replace("查询回款", "长".repeat(241)), "正文"))) {
            var detail = AgentFeedbackText.extract(new Turn(null, raw));
            assertEquals("正文", detail.answer());
            assertTrue(detail.progress().isEmpty());
            assertFalse(JSON.toJSONString(detail).contains("progress"));
        }
        String invalid = frame.replace("核验本周回款", "长".repeat(241))
                .replace("等待审核", "等\u200B待审核").replace("27", "9007199254740992");
        var step = AgentFeedbackText.extract(new Turn(null, richAnswer(invalid, "答"))).progress().getFirst();
        assertNull(step.details());
        assertNull(step.durationMs());
    }

    private static String richAnswer(String prefix, String answer) {
        return JSON.toJSONString(List.of(Map.of("type", "text", "text", prefix + answer,
                "answerLength", answer.length())));
    }

    private static String toolFrame(int sequence, String status) {
        return """
                {"schemaVersion":2,"sequence":%d,"actionId":"id","actionTitle":"查询回款","stage":"executing",
                "status":"%s","durationMs":27,"details":{"input":"核验本周回款","output":"等待审核","private":"内部"},
                "arguments":"内部","output":"内部","reasoning":"内部","description":"内部"}""".formatted(sequence, status);
    }

    @Test
    void hidesLegacyRunAndProgressFramesAndPreservesJsonAnswers() {
        String prefix = """
                {"runId":"r","conversationId":"c"}{"stage":"executing","status":"SUCCESS","actionId":"tool"}""";
        String answer = "{\"answer\":42}";
        var detail = AgentFeedbackText.extract(new Turn("[{\"type\":\"image\",\"fileId\":\"x\"}]", prefix + answer));
        assertEquals("", detail.question());
        assertEquals(answer, detail.answer());
        assertEquals("文本", AgentFeedbackText.extract(new Turn(null, prefix + "<think>推理</think>文本")).answer());
        assertEquals("[文档](url)", AgentFeedbackText.extract(new Turn(null, "[文档](url)")).answer());
    }

    @Test
    void quotesCellsIncludingLineBreaksAndNeutralizesSpreadsheetFormulas() {
        assertEquals("\"\"", AgentFeedbackService.csvCell(null));
        assertEquals("\"首行,\"\"引用\"\"\n次行\"", AgentFeedbackService.csvCell("首行,\"引用\"\n次行"));
        for (String value : List.of("=1", "  +1", "\t@1", "\r\n-1", "＝1")) {
            assertEquals("\"'" + value + "\"", AgentFeedbackService.csvCell(value));
        }
    }
}
