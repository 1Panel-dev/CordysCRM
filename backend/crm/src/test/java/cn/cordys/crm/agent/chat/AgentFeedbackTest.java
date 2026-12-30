package cn.cordys.crm.agent.chat;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.util.JSON;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.agent.client.AgentRunClient;
import cn.cordys.crm.agent.client.AgentRunResult;
import cn.cordys.crm.agent.constants.AgentFeedbackReason;
import cn.cordys.crm.agent.domain.AgentModel;
import cn.cordys.crm.agent.dto.AgentFeedbackRequest;
import cn.cordys.crm.agent.dto.AgentRunCreateRequest;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static cn.cordys.crm.agent.constants.AgentFeedbackReason.CONTEXT;
import static cn.cordys.crm.agent.constants.AgentFeedbackReason.OTHER;
import static cn.cordys.crm.agent.constants.AgentFeedbackReason.UNDERSTANDING;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class AgentFeedbackTest {
    private final AgentRunClient client = mock(AgentRunClient.class);
    private final AgentConversationService history = mock(AgentConversationService.class);
    private final AgentChatService chat = new AgentChatService();

    AgentFeedbackTest() {
        ReflectionTestUtils.setField(chat, "agentRunClient", client);
        ReflectionTestUtils.setField(chat, "agentConversationService", history);
    }

    @Test
    void newRunsOmitFeedbackAndContinuationOnlySerializesDistinctAllowlistedCodes() {
        var model = new AgentModel();
        model.setEnable(true);
        var run = AgentRunCreateRequest.from("conversation", "request", "本轮问题", model, null, false);
        assertFalse(JSON.toJSONString(run).contains("feedbackReasons"));
        assertFalse(JSON.toJSONString(run.toBuilder().feedbackReasons(List.of()).build()).contains("feedbackReasons"));
        var codes = AgentFeedbackReason.fromCodes("OTHER,其他,CONTEXT,自定义说明,CONTEXT");
        var json = JSON.toJSONString(run.toBuilder().feedbackReasons(codes).build());
        var body = AgentRunResult.eventData(json);
        assertEquals(List.of("CONTEXT", "OTHER"), body.get("feedbackReasons"));
        assertEquals("本轮问题", body.get("message"));
        assertFalse(json.contains("自定义说明"));
    }

    @Test
    void sendsOnlyDistinctLabelsAndKeepsTheTrimmedDescriptionInCrm() throws Exception {
        var request = new AgentFeedbackRequest();
        request.setReasons(List.of(OTHER, CONTEXT, CONTEXT));
        String text = "📝".repeat(200);
        request.setDescription("　" + text + "\n");
        chat.submitFeedback("run", false, request, "user", "org");
        verify(client).submitFeedback("run", false, "上下文错误, 其他", "user", "org");
        verify(history).feedback("run", false, new AgentFeedback(List.of(CONTEXT, OTHER), text), "user", "org");
    }

    @Test
    void discardsStaleDescriptionAfterOtherIsDeselected() throws Exception {
        var request = new AgentFeedbackRequest();
        request.setReasons(List.of(CONTEXT, UNDERSTANDING));
        request.setDescription("已取消的其他原因");
        chat.submitFeedback("run", false, request, "user", "org");
        verify(client).submitFeedback("run", false, "理解错误, 上下文错误", "user", "org");
        verify(history).feedback("run", false, new AgentFeedback(List.of(UNDERSTANDING, CONTEXT), null), "user", "org");
    }

    @Test
    void validatesReasonsAndDescriptionBeforeAnyExternalWrite() {
        try (var translator = mockStatic(Translator.class)) {
            var request = new AgentFeedbackRequest();
            request.setReasons(List.of());
            assertInvalid(request);
            request.setReasons(List.of(UNDERSTANDING, OTHER));
            assertInvalid(request);
            request.setDescription("\uFEFF\u00a0 \n　");
            assertInvalid(request);
            request.setDescription("字".repeat(201));
            assertInvalid(request);
            request.setReasons(null);
            request.setReason("其他");
            request.setDescription(null);
            assertInvalid(request);
        }
        verifyNoInteractions(client, history);
    }

    @Test
    void mapsOldClientsLabelsAndTreatsFreeTextAsLocalDescription() {
        var request = new AgentFeedbackRequest();
        request.setReason("理解错误, Wrong context");
        var feedback = AgentFeedback.parse(request);
        assertEquals("UNDERSTANDING,CONTEXT", feedback.codes());
        assertNull(feedback.description());
        request.setReason("预期按地区分组，结果未分组");
        var freeText = AgentFeedback.parse(request);
        assertEquals("其他", freeText.labels());
        assertEquals(request.getReason(), freeText.description());
        assertNull(AgentFeedback.parse(null).codes());
    }

    private void assertInvalid(AgentFeedbackRequest request) {
        assertThrows(GenericException.class, () -> chat.submitFeedback("run", false, request, "user", "org"));
    }
}
