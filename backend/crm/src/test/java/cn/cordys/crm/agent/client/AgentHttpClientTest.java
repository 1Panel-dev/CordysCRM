package cn.cordys.crm.agent.client;

import cn.cordys.common.security.ApiKeyHandler;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.dto.AgentRunCreateRequest;
import cn.cordys.crm.system.domain.UserKey;
import cn.cordys.crm.system.service.UserKeyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.net.http.HttpRequest;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AgentHttpClientTest {
    private final UserKeyService keys = mock(UserKeyService.class);
    private final AgentRunClient client = new AgentRunClient() {
        @Override
        protected <T> T execute(HttpRequest request, Class<T> type) {
            assertEquals("new", request.headers().firstValue(ApiKeyHandler.ACCESS_KEY).orElseThrow());
            assertEquals("new-secret", request.headers().firstValue(ApiKeyHandler.SECRET_KEY).orElseThrow());
            return type.cast(new RunStatus());
        }
    };

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(client, "userKeyService", keys);
        ReflectionTestUtils.setField(client, "callTimeout", Duration.ofSeconds(5));
        client.normalizedBaseUrl = "http://127.0.0.1";
    }

    @Test
    void serverErrorsAndTransportDetailsAreNotReturnedToUsers() {
        var failure = client.statusException(500, "{\"message\":\"private internal details\"}");
        assertEquals("fallback", AgentRunFailure.friendlyMessage(failure, "fallback"));
        assertEquals("fallback", AgentRunFailure.friendlyMessage(new IOException("internal"), "fallback"));
    }

    @Test
    void malformedErrorsRetainStatusWithoutTurningAmbiguousCreationIntoRejection() {
        for (String body : List.of("null", "<html>private</html>", "{\"type\":\"private\"")) {
            var failure = client.statusException(409, body);
            assertTrue(AgentRunFailure.isRetryableStreamFailure(failure));
            assertFalse(AgentRunFailure.isConversationBusy(failure));
            assertFalse(AgentRunFailure.isCreateRejected(failure));
            assertFalse(failure.getMessage().contains("private"));
            assertEquals("请求参数有误，请检查后重试",
                    AgentRunFailure.friendlyMessage(client.statusException(400, body), "fallback"));
        }
    }

    @Test
    void nestedHttpErrorRespectsTimeoutAndPublicMessagePrecedence() {
        var badRequest = client.statusException(400, "{\"message\":\" \",\"detail\":\"提示\",\"error\":\"其他\"}");
        assertEquals("提示", AgentRunFailure.friendlyMessage(new IOException(badRequest), "fallback"));
        var timeout = new HttpTimeoutException("private");
        timeout.initCause(badRequest);
        assertEquals("fallback", AgentRunFailure.friendlyMessage(timeout, "fallback"));
    }

    @Test
    void activeRequestsSkipUnusableKeysAndRespectOwnership() throws IOException {
        UserKey disabled = key("disabled");
        disabled.setEnable(false);
        UserKey expired = key("expired");
        expired.setForever(false);
        expired.setExpireTime(1L);
        UserKey foreign = key("foreign");
        foreign.setCreateUser("other");
        when(keys.getUserKeysInfo("owner")).thenReturn(List.of(disabled, expired, foreign, key("usable")));

        var headers = client.resolveUserHeaders("owner", true);

        assertEquals("usable", headers.get(ApiKeyHandler.ACCESS_KEY));
        assertEquals("usable-secret", headers.get(ApiKeyHandler.SECRET_KEY));
        assertEquals(headers, client.resolveUserHeaders("owner", false));
        verify(keys, never()).addUserKey("owner");
    }

    @Test
    void disabledKeysCannotTriggerRecreationOrLeaveDispatchUncertain() {
        UserKey disabled = key("disabled");
        disabled.setEnable(false);
        when(keys.getUserKeysInfo("owner")).thenReturn(List.of(disabled));

        IOException failure = assertThrows(IOException.class, () -> client.resolveUserHeaders("owner", true));

        assertTrue(AgentRunFailure.isCreateRejected(failure));
        assertFalse(AgentRunFailure.isRetryableStreamFailure(failure));
        assertFalse(AgentRunFailure.isCreateRejected(new IOException()));
        verify(keys, never()).addUserKey("owner");
    }

    @Test
    void invalidRequestHeaderIsRejectedBeforeSendingAndDoesNotExposeCredentials() {
        when(keys.getUserKeysInfo("owner")).thenReturn(List.of(key("new")));
        var request = AgentRunCreateRequest.builder().dispatchToken("invalid\nsensitive").build();

        var failure = assertThrows(IOException.class, () -> client.createInteractiveRun(request, "owner", "org"));

        assertTrue(AgentRunFailure.isCreateRejected(failure));
        assertFalse(failure.getMessage().contains("sensitive"));
        assertFalse(AgentRunFailure.isCreateRejected(new IOException("unconfirmed")));
    }

    @Test
    void firstActiveRequestCanInitializeAKeyWhenNoneExist() throws Exception {
        when(keys.getUserKeysInfo("owner")).thenReturn(List.of()).thenReturn(List.of(key("new")));

        client.createInteractiveRun(AgentRunCreateRequest.builder().build(), "owner", "org");
        verify(keys).addUserKey("owner");
    }

    @Test
    void scheduledRunsAndExistingRunOperationsNeverRecreateDeletedKeys() {
        when(keys.getUserKeysInfo("owner")).thenReturn(List.of());
        var request = AgentRunCreateRequest.builder().build();
        IOException failure = assertThrows(IOException.class, () -> client.createBackgroundRun(request, "owner", "org"));
        assertTrue(AgentRunFailure.isCreateRejected(failure));
        assertThrows(IOException.class, () -> client.readArchiveSnapshot("run", "request", "owner", "org"));
        assertThrows(IOException.class, () -> client.findRunByRequest("request", "owner", "org"));
        assertThrows(IOException.class, () -> client.cancelRun("run", "owner", "org"));
        assertThrows(IOException.class, () -> client.cancelRunByRequest("request", "owner", "org"));
        assertThrows(IOException.class, () -> client.submitFeedback("run", true, "", "owner", "org"));
        verify(keys, never()).addUserKey(any());
    }

    private UserKey key(String accessKey) {
        UserKey key = new UserKey();
        key.setCreateUser("owner");
        key.setEnable(true);
        key.setForever(true);
        key.setAccessKey(accessKey);
        key.setSecretKey(accessKey + "-secret");
        return key;
    }

    @Test
    void onlyAnExplicitCreationLockConflictEndsPendingDispatch() {
        var client = new AgentRunClient();
        String type = "urn:cordys:agent:conversation-busy";
        String busy = JSON.toJSONString(Map.of("type", type, "instance", "/api/v1/runs"));
        var rejected = client.statusException(409, busy);
        assertTrue(AgentRunFailure.isConversationBusy(rejected));
        assertTrue(AgentRunFailure.isCreateRejected(rejected));
        assertFalse(AgentRunFailure.isCreateRejected(client.statusException(503, busy)));
        for (String body : List.of("该会话已有运行中的任务", JSON.toJSONString(Map.of("detail", type)),
                JSON.toJSONString(Map.of("type", type, "instance", "/api/v1/runs/run/events")))) {
            assertFalse(AgentRunFailure.isCreateRejected(client.statusException(409, body)));
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {408, 409, 499, 500, 502, 503, 504})
    void ambiguousCreationIsNotARejectedRequest(int status) {
        var client = new AgentRunClient();
        assertFalse(AgentRunFailure.isCreateRejected(client.statusException(status, "")));
        assertTrue(AgentRunFailure.isCreateRejected(client.statusException(403, "")));
    }
}
