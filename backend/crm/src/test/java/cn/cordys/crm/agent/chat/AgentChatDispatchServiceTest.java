package cn.cordys.crm.agent.chat;

import cn.cordys.common.exception.GenericException;
import cn.cordys.crm.agent.client.AgentRunClient;
import cn.cordys.crm.agent.client.AgentRunResult;
import cn.cordys.crm.agent.domain.AgentChatDispatch;
import cn.cordys.crm.agent.domain.AgentChatDispatch.Key;
import cn.cordys.crm.agent.domain.AgentChatDispatch.State;
import cn.cordys.crm.agent.dto.AgentChatRequest;
import cn.cordys.crm.agent.dto.AgentRunAttachment;
import cn.cordys.crm.agent.dto.AgentRunCreateRequest;
import cn.cordys.crm.agent.dto.AgentRunMcpServer;
import cn.cordys.crm.agent.mapper.ExtAgentChatRequestMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentChatDispatchServiceTest {

    private static final Key KEY = new Key("org", "user", "request");

    private static ExtAgentChatRequestMapper mapper(BiFunction<String, Object[], Object> behavior) {
        var type = ExtAgentChatRequestMapper.class;
        return (ExtAgentChatRequestMapper) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> {
                    assertEquals(KEY, args[0]);
                    return behavior.apply(method.getName(), args);
                });
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void registerChecksOwnershipBeforeFreezingOnlyReferencesAndPolicy(boolean first) {
        var calls = new ArrayList<String>();
        var conversations = new AgentConversationService() {
            @Override
            public void prepareConversation(String id, String message, String user, String org) {
                calls.add("prepare");
                assertEquals(List.of("chat", "问题", "user", "org"), List.of(id, message, user, org));
            }

            @Override
            public void lockConversation(String id, String user, String org) {
                calls.add("lock");
                assertEquals(List.of("chat", "user", "org"), List.of(id, user, org));
            }
        };
        var requests = mapper((method, args) -> {
            calls.add(method);
            assertEquals("chat", args[1]);
            var input = AgentRunResult.eventData((String) args[2]);
            var policy = AgentRunResult.eventData((String) args[3]);
            assertEquals("问题", input.get("message"));
            assertEquals(List.of("file"), input.get("attachmentIds"));
            assertEquals(List.of("image"), input.get("picIds"));
            assertEquals("model", policy.get("modelId"));
            assertEquals(42, policy.get("modelVersion"));
            assertEquals(1, policy.get("version"));
            assertFalse(policy.containsKey("contextWindow"));
            assertEquals(org.apache.commons.codec.digest.DigestUtils.sha256Hex((String) args[2]), args[5]);
            ((AgentChatDispatch) args[6]).setRegistrationSeq(42L);
            assertEquals(List.of("server"), policy.get("mcpIds"));
            assertEquals(true, policy.get("richAnswer"));
            String stored = args[2].toString() + args[3];
            var secrets = List.of("model-secret", "mcp-secret", "Authorization", "inline-data", "private.test");
            for (String secret : secrets) {
                assertFalse(stored.contains(secret));
            }
            return null;
        });
        var source = new AgentChatRequest();
        source.setConversationId(first ? null : "chat");
        source.setMessage("问题");
        source.setAttachmentIds(List.of("file"));
        source.setPicIds(List.of("image"));
        source.setMcpIds(List.of("server"));
        var file = new AgentRunAttachment();
        file.setData("inline-data");
        var run = AgentRunCreateRequest.builder().requestId(KEY.requestId()).conversationId("chat")
                .model(AgentRunCreateRequest.Model.builder().id("model").version(42L).apiKey("model-secret").build())
                .attachments(List.of(file)).richAnswer(true)
                .mcpServers(List.of(new AgentRunMcpServer("test", "http", "https://private.test",
                        Map.of("Authorization", "mcp-secret")))).build();
        var attachments = new AgentChatAttachmentService();
        try (var prepared = attachments.prepareForRegistration(null, null, "org", "chat", "user")) {
            assertEquals(42L, new AgentChatDispatchService(requests, conversations, attachments)
                    .register(KEY, source, run, prepared));
        }
        assertEquals(List.of(first ? "prepare" : "lock", "register"), calls);
    }

    @Test
    void lostClaimOnlyStopsForCancellationAndStaleRejectFails() {
        var row = new AgentChatDispatch();
        var requests = mapper((method, args) -> switch (method) {
            case "claim" -> {
                assertEquals("chat", args[1]);
                yield row.getDispatchState() == State.REGISTERED ? 1 : 0;
            }
            case "reject" -> 0;
            case "find" -> row;
            default -> throw new AssertionError(method);
        });
        var service = new AgentChatDispatchService(requests, new AgentConversationService(), new AgentChatAttachmentService());
        row.setDispatchState(State.REGISTERED);
        assertEquals(1L, service.claim(KEY, "chat", "token"));
        row.setDispatchState(State.DISPATCHING);
        assertThrows(GenericException.class, () -> service.claim(KEY, "chat", "token"));
        assertThrows(GenericException.class, () -> service.reject(KEY, "chat", 1));
        row.setDispatchState(State.CANCELLED);
        assertEquals(0L, service.claim(KEY, "chat", "token"));
    }

    @Test
    void bindingReconcilesOnlyAnExactMatchAndPreservesConcurrentCancellation() {
        var row = new AgentChatDispatch();
        row.setConversationId("chat");
        row.setDispatchState(State.BOUND);
        row.setDispatchVersion(1);
        row.setRunId("run");
        var requests = mapper((method, args) -> switch (method) {
            case "bind" -> {
                assertEquals(List.of("chat", 1L, "run"), List.of(args[1], args[2], args[3]));
                yield 0;
            }
            case "cancel" -> null;
            case "find" -> row;
            default -> throw new AssertionError(method);
        });
        var service = new AgentChatDispatchService(requests, new AgentConversationService(), new AgentChatAttachmentService());
        var run = new AgentRunClient.RunStatus();
        run.setRequestId(KEY.requestId());
        run.setConversationId("chat");
        run.setRunId("run");
        assertThrows(GenericException.class, () -> service.bind(KEY, "chat", 1, run));
        run.setDispatchVersion(2L);
        assertThrows(GenericException.class, () -> service.bind(KEY, "chat", 1, run));
        run.setDispatchVersion(1L);
        run.setRequestId("Request");
        assertThrows(GenericException.class, () -> service.bind(KEY, "chat", 1, run));
        run.setRequestId(KEY.requestId());
        for (String invalid : List.of("", "invalid/run", "a".repeat(33))) {
            run.setRunId(invalid);
            assertThrows(GenericException.class, () -> service.bind(KEY, "chat", 1, run));
        }
        run.setRunId("run");
        assertFalse(service.bind(KEY, "chat", 1, run));
        row.setCancelRequested(true);
        assertTrue(service.bind(KEY, "chat", 1, run));
        assertTrue(service.cancel(KEY, "chat", "run").isCancelRequested());
        assertThrows(GenericException.class, () -> service.cancel(KEY, "Chat", "run"));
        assertThrows(GenericException.class, () -> service.cancel(KEY, "chat", "other"));
        row.setRunId("other");
        assertThrows(GenericException.class, () -> service.bind(KEY, "chat", 1, run));
        row.setDispatchState(State.DELETED);
        assertThrows(GenericException.class, () -> service.cancel(KEY, null, null));
    }
}
