package cn.cordys.crm.agent.chat;

import cn.cordys.crm.agent.domain.AgentConversation;
import cn.cordys.crm.agent.domain.AgentMessage;
import cn.cordys.crm.agent.mapper.ExtAgentChatRequestMapper;
import cn.cordys.crm.agent.mapper.ExtAgentConversationMapper;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.DirectFieldAccessor;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentConversationServiceTest {

    @Test
    void longRequestFallbackUsesTheWholeIdAndKeepsTheOriginalRequest() {
        String prefix = "11111111-1111-4111-8111-11111111";
        var first = new ChatRecordCollector(prefix + "0001", "c", "问题", "user", null, null);
        var second = new ChatRecordCollector(prefix + "0002", "c", "问题", "user", null, null);
        String stored = AgentMessageIds.historyRunId(first);
        assertEquals(32, stored.length());
        assertNotEquals(prefix, stored);
        assertNotEquals(stored, AgentMessageIds.historyRunId(second));
        assertEquals(stored, AgentMessageIds.historyRunId(first));
        assertEquals(prefix + "0001", first.getRequestId());
        first.setRunId("actual-run");
        assertEquals("actual-run", AgentMessageIds.historyRunId(first));
    }

    @Test
    void stableAssistantIdUsesExactPrincipalAndCompleteCockpitRequest() {
        String request = "x".repeat(159) + "a";
        String prefix = AgentMessageIds.requestMessagePrefix("org", "user", request);
        assertTrue(prefix.matches("r[0-9a-f]{30}"));
        assertNotEquals(prefix, AgentMessageIds.requestMessagePrefix("Org", "user", request));
        assertNotEquals(prefix, AgentMessageIds.requestMessagePrefix("org", "User", request));
        assertNotEquals(prefix, AgentMessageIds.requestMessagePrefix("org", "user", "x".repeat(159) + "A"));
        assertNotEquals(AgentMessageIds.requestMessagePrefix("a:b", "c", "d"),
                AgentMessageIds.requestMessagePrefix("a", "b:c", "d"));
        for (String invalid : List.of("", " ", "a b", "x".repeat(161), "?", "a/b")) {
            assertNull(AgentMessageIds.requestMessagePrefix("org", "user", invalid));
        }
    }

    @Test
    void savedPairKeepsBodyAndRunAndCanBeLocatedByRequestAfterRedisLoss() {
        var rows = new ArrayList<AgentMessage>();
        var service = new AgentConversationService();
        var fields = new DirectFieldAccessor(service);
        fields.setPropertyValue("agentChatAttachmentService", new AgentChatAttachmentService());
        fields.setPropertyValue("agentMessageMapper", Proxy.newProxyInstance(BaseMapper.class.getClassLoader(),
                new Class<?>[]{BaseMapper.class}, (proxy, method, args) -> {
                    assertEquals("batchInsert", method.getName());
                    ((List<?>) args[0]).forEach(row -> rows.add((AgentMessage) row));
                    return rows.size();
                }));
        var type = ExtAgentConversationMapper.class;
        fields.setPropertyValue("extAgentConversationMapper", Proxy.newProxyInstance(type.getClassLoader(),
                new Class<?>[]{type}, (proxy, method, args) -> switch (method.getName()) {
                    case "lockConversation" -> "conversation";
                    case "hasAssistantMessage" -> false;
                    case "selectSavedRequests" -> {
                        assertEquals(List.of(rows.getLast().getId()), args[0]);
                        assertEquals("user", args[1]);
                        assertEquals("org", args[2]);
                        yield List.of(rows.getLast());
                    }
                    default -> throw new AssertionError(method);
                }));
        var requests = ExtAgentChatRequestMapper.class;
        fields.setPropertyValue("extAgentChatRequestMapper", Proxy.newProxyInstance(requests.getClassLoader(),
                new Class<?>[]{requests}, (proxy, method, args) -> {
                    assertEquals("archive", method.getName());
                    assertEquals(2, rows.size());
                    assertEquals("conversation", args[1]);
                    assertEquals("unchanged", args[2]);
                    return 1;
                }));
        var record = new ChatRecordCollector("request", "conversation", "问题", "user", null, null);
        record.setRunId("unchanged");
        record.setRegistrationSeq(42L);
        record.completeAnswer(Map.of("richAnswer", true, "text", "回答"), "回答");
        assertTrue(service.saveHistory(record, "user", "org"));
        assertEquals(List.of("USER", "ASSISTANT"), rows.stream().map(AgentMessage::getRole).toList());
        assertEquals(List.of(42L, 42L), rows.stream().map(AgentMessage::getRegistrationSeq).toList());
        assertTrue(rows.getFirst().getId().compareTo(rows.getLast().getId()) < 0);
        assertEquals(32, rows.getLast().getId().length());
        assertEquals("unchanged", rows.getLast().getRunId());
        assertEquals(record.getAssistantReply(), rows.getLast().getContent());
        String alias = "\uFEFF request\u00A0";
        assertEquals("unchanged", service.savedRun(alias, "user", "org").getRunId());
        assertEquals(Map.of("request", "conversation", alias, "conversation"),
                service.savedConversations(List.of(alias, "request", "request", " "), "user", "org"));
    }

    @Test
    void interruptedStreamCreatesNeitherMessagesNorUsage() {
        var record = new ChatRecordCollector("request", "conversation", "问题", "user", null, null);
        record.setRunId("run");
        record.appendFrame("已收到进度");
        assertFalse(new AgentConversationService().saveHistory(record, "user", "org"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void locksOwnedConversationBeforeRecognizingReplay(boolean firstTurn) {
        var calls = new ArrayList<String>();
        var type = ExtAgentConversationMapper.class;
        Object mapper = Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> {
            calls.add(method.getName());
            return switch (method.getName()) {
                case "insertConversationIfAbsent" -> {
                    var conversation = (AgentConversation) args[0];
                    assertEquals("conversation", conversation.getId());
                    assertEquals("org", conversation.getOrganizationId());
                    assertEquals("user", conversation.getUserId());
                    yield null;
                }
                case "lockConversation" -> {
                    assertArrayEquals(new Object[]{"conversation", "user", "org"}, args);
                    yield "conversation";
                }
                case "hasAssistantMessage" -> {
                    assertArrayEquals(new Object[]{"conversation", "user", "org", firstTurn ? "run" : "request"}, args);
                    yield true;
                }
                default -> throw new AssertionError(method);
            };
        });
        var service = new AgentConversationService();
        new DirectFieldAccessor(service).setPropertyValue("extAgentConversationMapper", mapper);
        var record = new ChatRecordCollector("request", "conversation", "问题", "user", List.of("file"), null);
        if (firstTurn) {
            service.prepareConversation("conversation", "问题", "user", "org");
            record.setRunId("run");
            record.completeAnswer(Map.of(), "回答");
        } else {
            record.completeFailure("已中止", true);
        }

        // 重放应在任何附件转存、消息和计费写入之前返回。
        assertFalse(service.saveHistory(record, "user", "org"));
        assertEquals(firstTurn
                ? List.of("insertConversationIfAbsent", "lockConversation", "lockConversation", "hasAssistantMessage")
                : List.of("lockConversation", "hasAssistantMessage"), calls);
    }
}
