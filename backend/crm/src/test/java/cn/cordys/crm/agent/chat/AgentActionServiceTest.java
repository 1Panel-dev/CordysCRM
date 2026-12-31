package cn.cordys.crm.agent.chat;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.client.AgentRunClient;
import cn.cordys.crm.agent.domain.AgentWriteAction;
import cn.cordys.crm.agent.dto.AgentActionRequest;
import cn.cordys.crm.agent.dto.AgentConfirmRequest;
import cn.cordys.crm.agent.dto.AgentConfirmResponse;
import cn.cordys.crm.agent.mapper.ExtAgentWriteActionMapper;
import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentActionServiceTest {
    private static final String ID = "a".repeat(32);
    private long expires = System.currentTimeMillis() + 120000;
    private boolean registered = true;
    private int currentVersion = 1;
    private Runnable duringSnapshot;
    private String decision;
    private boolean delivered;
    private boolean lost;
    private int sends;
    private int decisions;
    private final Map<String, Object> interaction = new HashMap<>(Map.of("type", "confirmation",
            "interactionId", "dialog", "writeId", ID, "previewVersion", 1, "expiresAt", expires,
            "title", "标题", "description", "预览"));
    private final AgentRunClient client = new AgentRunClient() {
        @Override
        public Map<String, Object> readArchiveSnapshot(String runId, String requestId, String userId, String orgId) {
            if (duringSnapshot != null) {
                duringSnapshot.run();
            }
            return Map.of("runId", "run", "requestId", "request", "status", "running", "dispatchVersion", 1,
                    "conversationId", "conversation", "pendingInteraction", interaction);
        }

        @Override
        public void sendDecision(AgentWriteAction action) throws IOException {
            assertEquals(decision, action.decision());
            sends++;
            if (lost) {
                throw new IOException("response lost");
            }
        }
    };

    private AgentWriteAction action() {
        return new AgentWriteAction(ID, "dialog", "digest", currentVersion, expires, decision, delivered ? 1L : null,
                "org", "user", "request", "conversation", "run", 1, true);
    }

    private final ExtAgentWriteActionMapper mapper = (ExtAgentWriteActionMapper) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[]{ExtAgentWriteActionMapper.class},
            (self, method, args) -> switch (method.getName()) {
                case "find" -> registered ? action() : null;
                case "preview" -> new ExtAgentWriteActionMapper.Preview("{\"title\":\"标题\",\"details\":\"预览\"}");
                case "decide" -> {
                    if (decision != null) {
                        yield 0;
                    }
                    decisions++;
                    decision = (String) args[1];
                    yield 1;
                }
                case "claimDelivery" -> 1;
                case "delivered" -> {
                    delivered = true;
                    yield null;
                }
                default -> throw new AssertionError(method);
            });
    private final AgentDecisionDelivery delivery = new AgentDecisionDelivery(mapper, client);
    private final AgentActionService service = new AgentActionService(mapper, null, delivery, null);

    private AgentConfirmResponse confirm(int version, AgentConfirmRequest.Outcome outcome) {
        return confirm(ID, version, outcome);
    }

    private AgentConfirmResponse confirm(String writeId, Integer version, AgentConfirmRequest.Outcome outcome) {
        var request = new AgentConfirmRequest();
        request.setWriteId(writeId);
        request.setPreviewVersion(version);
        request.setAnswers(outcome == AgentConfirmRequest.Outcome.ANSWERED ? Map.of("名称", "客户") : Map.of());
        request.setOutcome(outcome);
        return service.confirm("dialog", request, "user", "org");
    }

    private static void assertExpired(AgentConfirmResponse response) {
        assertFalse(response.isSuccess());
        assertEquals("dialog", response.getDialogId());
        assertEquals("交互已失效", response.getErrorMessage());
    }

    @Test
    void receiptOmitsUnknownRecordIdAndKeepsCreateTarget() {
        var receipt = new ExtAgentWriteActionMapper.Receipt(0, "", null, 1L);
        var data = JSON.parseToMap(JSON.toJSONString(receipt));
        assertFalse(data.containsKey("recordId"));
        assertEquals("", data.get("targetId"));
    }

    @ParameterizedTest
    @CsvSource({"CONFIRMED,CANCELLED", "CANCELLED,CONFIRMED"})
    void savesOnceBeforeDeliveryAndRejectsConflictingDecisions(
            AgentConfirmRequest.Outcome first, AgentConfirmRequest.Outcome conflicting) {
        assertExpired(confirm(0, first));
        assertTrue(confirm(1, first).isSuccess());
        assertTrue(confirm(1, first).isSuccess());
        assertExpired(confirm(1, conflicting));
        assertExpired(confirm(2, first));
        assertEquals(first.name(), decision);
        assertEquals(1, decisions);
        assertEquals(1, sends);
        assertTrue(delivered);
    }

    @ParameterizedTest
    @EnumSource(AgentConfirmRequest.Outcome.class)
    void onlyUnregisteredInteractionsWithoutBindingsMayUseTheLegacyPath(AgentConfirmRequest.Outcome outcome) {
        assertExpired(confirm(null, null, outcome));
        assertExpired(confirm(ID, null, outcome));
        assertExpired(confirm(null, 1, outcome));
        assertExpired(confirm("b".repeat(32), 1, outcome));
        registered = false;
        assertExpired(confirm(ID, 1, outcome));
        assertExpired(confirm(ID, null, outcome));
        assertExpired(confirm(null, 1, outcome));
        assertNull(confirm(null, null, outcome));
        assertEquals(0, decisions);
        assertEquals(0, sends);
    }

    @Test
    void registeredPreviewRejectsAnswersExpiredAndReplacedInteractions() {
        assertExpired(confirm(1, AgentConfirmRequest.Outcome.ANSWERED));
        interaction.put("interactionId", "other");
        assertExpired(confirm(1, AgentConfirmRequest.Outcome.CONFIRMED));
        expires = System.currentTimeMillis() - 1;
        duringSnapshot = () -> {
            throw new AssertionError("已过期的提案不应访问执行端");
        };
        assertExpired(confirm(1, AgentConfirmRequest.Outcome.CANCELLED));
        assertEquals(0, decisions);
        assertEquals(0, sends);
    }

    @ParameterizedTest
    @CsvSource({"CONFIRMED,1,true,true", "CONFIRMED,1,false,true", "CANCELLED,1,true,false", "CONFIRMED,2,true,false"})
    void concurrentDecisionIsIdempotentOnlyForTheSamePreviewAndOutcome(
            String winner, int version, boolean waiting, boolean success) {
        duringSnapshot = () -> {
            decision = winner;
            currentVersion = version;
            delivered = true;
            if (!waiting) {
                interaction.clear();
            }
        };
        var response = confirm(1, AgentConfirmRequest.Outcome.CONFIRMED);
        if (success) {
            assertTrue(response.isSuccess());
        } else {
            assertExpired(response);
        }
        assertEquals(0, decisions);
        assertEquals(0, sends);
    }

    @ParameterizedTest
    @ValueSource(strings = {"interactionId", "writeId", "previewVersion", "type", "expiresAt"})
    void lostResponseCanOnlyRedeliverToTheSameWaitingInteraction(String key) {
        lost = true;
        assertTrue(confirm(1, AgentConfirmRequest.Outcome.CONFIRMED).isSuccess());
        assertFalse(delivered);
        lost = false;
        var original = interaction.put(key, "different");
        delivery.send(action());
        assertEquals(1, sends);
        interaction.put(key, original);
        delivery.send(action());
        assertEquals(2, sends);
        assertTrue(delivered);
    }

    @Test
    void displayedContentMustMatchTheFrozenPreview() {
        assertTrue(service.visible(interaction, "run", "user", "org"));
        interaction.put("description", "变更");
        assertFalse(service.visible(interaction, "run", "user", "org"));
    }

    @Test
    void internalGrantBindsActualToolArgumentsAndTargetVersion() {
        String args = "{\"module\":\"account\",\"id\":\"customer\"}";
        var update = new AgentActionRequest.Item("crm_record_update", args, Map.of("customer", 123L));
        var input = new AgentActionRequest("request", "conversation", "run", 1, "proposal", "dialog",
                update.tool(), "preview", List.of(update));
        var item = AgentActionProposal.prepare(input, "secret", ID).getFirst();
        String digest = DigestUtils.sha256Hex(args);
        String token = DigestUtils.sha256Hex(String.join(":", "secret", ID, "0", update.tool(), digest));
        assertEquals(DigestUtils.sha256Hex(String.join(":", token, update.tool(), digest)), item.proofHash());
        assertEquals("ACCOUNT", item.module());
        var wrong = new AgentActionRequest.Item(update.tool(), args, Map.of("other", 123L));
        var invalid = new AgentActionRequest("request", "conversation", "run", 1, "proposal", "dialog",
                update.tool(), "preview", List.of(wrong));
        assertThrows(GenericException.class, () -> AgentActionProposal.prepare(invalid, "secret", ID));
    }

    @Test
    void conversionBindsOnlyTheSourcePlanVersion() {
        String args = "{\"module\":\"follow-record\",\"sourcePlanId\":\"plan\"}";
        var versions = Map.of("plan", 123L);
        var item = AgentActionProposal.prepare(createRequest(args, versions), "secret", ID).getFirst();
        assertEquals("FOLLOW_RECORD", item.module());
        assertEquals(JSON.toJSONString(versions), item.versions());
        assertThrows(GenericException.class, () ->
                AgentActionProposal.prepare(createRequest(args, Map.of()), "secret", ID));
        assertThrows(GenericException.class, () ->
                AgentActionProposal.prepare(createRequest(args, Map.of("other", 123L)), "secret", ID));
        assertThrows(GenericException.class, () -> AgentActionProposal.prepare(
                createRequest(args.replace("follow-record", "account"), versions), "secret", ID));
    }

    private AgentActionRequest createRequest(String args, Map<String, Long> versions) {
        var item = new AgentActionRequest.Item("crm_record_create", args, versions);
        return new AgentActionRequest("request", "conversation", "run", 1, "proposal", "dialog",
                item.tool(), "preview", List.of(item));
    }

    @ParameterizedTest
    @ValueSource(strings = {"[]", "[\"a\",\"a\"]", "[\"a\",\"c\"]", "\"a\"", "null"})
    void batchTargetsMustMatchAllFrozenVersionsExactly(String ids) {
        var batch = new AgentActionRequest.Item("crm_record_batch_update",
                "{\"module\":\"customer\",\"ids\":" + ids + "}", Map.of("a", 1L, "b", 2L));
        var request = new AgentActionRequest("request", "conversation", "run", 1, "proposal", "dialog",
                batch.tool(), "preview", List.of(batch));
        assertThrows(GenericException.class, () -> AgentActionProposal.prepare(request, "secret", ID));
    }
}
