package cn.cordys.crm.agent.mcp;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.domain.AgentMcpConfig;
import cn.cordys.crm.agent.dto.AgentRunCreateRequest;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AgentMcpConfigServiceTest {
    @Test
    void normalizesCommonRemoteTransportFieldsAndAliases() {
        AgentMcpConfig config = new AgentMcpConfig();
        config.setName("postgres");
        config.setUserId("user");
        config.setOrganizationId("org");
        for (String field : List.of("transport", "type", "transportType")) {
            for (String alias : List.of("streamable_http", "streamable-http", "streamableHttp", "http", " HTTP ")) {
                config.setConfigJson(JSON.toJSONString(Map.of(
                        "url", "https://mcp.example.com/mcp", field, alias)));
                assertEquals("streamable-http", AgentMcpConfigService.toRunServer(config, "user", "org").type(),
                        field + "=" + alias);
            }
            config.setConfigJson(JSON.toJSONString(Map.of(
                    "url", "https://mcp.example.com/sse", field, " SSE ")));
            assertEquals("sse", AgentMcpConfigService.toRunServer(config, "user", "org").type());
        }
    }

    @Test
    void acceptsMatchingProtocolsAndRejectsConflictsOrUnsupportedTransports() {
        AgentMcpConfig config = new AgentMcpConfig();
        config.setName("postgres");
        config.setUserId("user");
        config.setOrganizationId("org");
        config.setConfigJson("""
                {"url":"https://mcp.example.com/mcp","type":"http","transport":"streamable_http","transportType":"streamableHttp"}
                """);
        assertEquals("streamable-http", AgentMcpConfigService.toRunServer(config, "user", "org").type());
        for (String fields : List.of("\"type\":\"sse\",\"transport\":\"http\"",
                "\"type\":\"http\",\"transportType\":\"sse\"", "\"transport\":\"stdio\"",
                "\"transport\":\"websocket\"", "\"transport\":42", "\"type\":true",
                "\"transport\":{\"type\":\"stdio\",\"command\":\"node\"}",
                "\"transport\":{\"type\":\"http\",\"url\":\"https://other.example.com/mcp\"}",
                "\"headers\":{\"Authorization\":\"a\"},\"transport\":{\"type\":\"http\",\"headers\":{\"Authorization\":\"b\"}}")) {
            config.setConfigJson("{\"url\":\"https://mcp.example.com/mcp\"," + fields + "}");
            assertThrows(GenericException.class, () -> AgentMcpConfigService.toRunServer(config, "user", "org"), fields);
        }
    }

    @Test
    void importsCommonServerMapsAndNestedTransportWithoutLosingHeaders() {
        Map<String, Object> transport = Map.of("type", "streamableHttp", "url", "https://mcp.example.com/mcp",
                "headers", Map.of("Authorization", "Bearer test-token"));
        for (String root : List.of("mcpServers", "servers")) {
            for (Map<String, Object> server : List.of(transport, Map.<String, Object>of("transport", transport))) {
                var servers = AgentMcpConfigService.extractServers(JSON.toJSONString(Map.of(root, Map.of("postgres", server))));
                assertEquals(1, servers.size());
                AgentMcpConfig config = new AgentMcpConfig();
                config.setName("postgres");
                config.setUserId("user");
                config.setOrganizationId("org");
                config.setConfigJson(JSON.toJSONString(servers.get("postgres")));
                var resolved = AgentMcpConfigService.toRunServer(config, "user", "org");
                assertEquals("streamable-http", resolved.type());
                assertEquals("https://mcp.example.com/mcp", resolved.url());
                assertEquals(Map.of("Authorization", "Bearer test-token"), resolved.headers());
            }
        }
        assertThrows(IllegalArgumentException.class, () -> AgentMcpConfigService.extractServers(
                JSON.toJSONString(Map.of("mcpServers", Map.of("a", transport), "servers", Map.of("b", transport)))));
    }

    @Test
    void resolvesRemoteConfigOnlyForItsOwnerAndOrganization() {
        AgentMcpConfig config = new AgentMcpConfig();
        config.setName("查询");
        config.setUserId("user-a");
        config.setOrganizationId("org-a");
        config.setConfigJson("""
                {"type":"http","url":"https://mcp.example.com/mcp","headers":{"Authorization":"Bearer test-token"}}
                """);
        var server = AgentMcpConfigService.toRunServer(config, "user-a", "org-a");
        assertEquals("streamable-http", server.type());
        assertEquals("Bearer test-token", server.headers().get("Authorization"));
        assertThrows(GenericException.class, () -> AgentMcpConfigService.toRunServer(config, "user-b", "org-a"));
        assertThrows(GenericException.class, () -> AgentMcpConfigService.toRunServer(config, "user-a", "org-b"));
        assertThrows(GenericException.class, () -> AgentMcpConfigService.toRunServer(null, "user-a", "org-a"));
        var request = AgentRunCreateRequest.builder().conversationId("c").build()
                .toBuilder().mcpServers(List.of(server)).build();
        assertTrue(JSON.toJSONString(request).contains("mcpServers"));
        assertTrue(JSON.toJSONString(request).contains("Bearer test-token"));
        assertFalse(request.toString().contains("test-token"));
        assertFalse(server.toString().contains("test-token"));
        config.setConfigJson("{\"url\":\"https://mcp.example.com/sse\"}");
        assertEquals("sse", AgentMcpConfigService.toRunServer(config, "user-a", "org-a").type());
        config.setConfigJson("{\"command\":\"node\",\"url\":\"https://mcp.example.com/sse\"}");
        assertThrows(GenericException.class, () -> AgentMcpConfigService.toRunServer(config, "user-a", "org-a"));
    }

    @Test
    void emptySelectionNeedsNoDatabaseAndDuplicateSelectionFailsClosed() {
        var service = new AgentMcpConfigService();
        assertTrue(service.resolveForRun(null, "user", "org").isEmpty());
        assertTrue(service.resolveForRun(List.of(), "user", "org").isEmpty());
        assertThrows(GenericException.class, () -> service.resolveForRun(List.of("id", "id"), "user", "org"));
    }

    @Test
    void rejectsNonTextHeadersAndNestedCommandsBeforeStorage() {
        var headers = Map.of("url", "https://example.org", "headers", Map.of("X-Test", 42));
        assertThrows(IllegalArgumentException.class, () -> AgentMcpServerParser.parse("test", headers));
        var command = Map.of("transport", Map.of("url", "https://example.org", "command", "local"));
        assertThrows(IllegalArgumentException.class, () -> AgentMcpServerParser.parse("test", command));
    }

    @Test
    void resolvesServersInSelectionOrderAndRejectsMissingOrForeignEntries(@Mock BaseMapper<AgentMcpConfig> mapper) {
        var service = new AgentMcpConfigService();
        ReflectionTestUtils.setField(service, "agentMcpConfigMapper", mapper);
        var first = server("one");
        var second = server("two");
        when(mapper.selectListByLambda(any())).thenReturn(List.of(second, first));
        var servers = service.resolveForRun(List.of("one", "two"), "user", "org");
        assertEquals("one", servers.getFirst().name());
        assertEquals("two", servers.getLast().name());
        verify(mapper).selectListByLambda(any());
        assertThrows(GenericException.class, () -> service.resolveForRun(List.of("missing"), "user", "org"));
        second.setOrganizationId("other");
        assertThrows(GenericException.class, () -> service.resolveForRun(List.of("one", "two"), "user", "org"));
    }

    private static AgentMcpConfig server(String id) {
        var config = new AgentMcpConfig();
        config.setId(id);
        config.setName(id);
        config.setUserId("user");
        config.setOrganizationId("org");
        config.setConfigJson(JSON.toJSONString(Map.of("url", "https://example.org/mcp")));
        return config;
    }
}
