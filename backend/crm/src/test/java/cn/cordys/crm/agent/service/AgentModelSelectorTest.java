package cn.cordys.crm.agent.service;

import cn.cordys.crm.agent.config.AgentModelApiKeyConfig;
import cn.cordys.crm.agent.dto.AgentModelChatCandidate;
import cn.cordys.crm.agent.mapper.ExtAgentModelMapper;
import cn.cordys.mybatis.interceptor.MybatisInterceptor;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.session.ResultHandler;
import org.apache.ibatis.session.RowBounds;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class AgentModelSelectorTest {

    private final ExtAgentModelMapper models = mock(ExtAgentModelMapper.class);
    private final AgentModelSelector selector = new AgentModelSelector(models);

    private static AgentModelChatCandidate candidate(String id, String owner) {
        var model = new AgentModelChatCandidate();
        model.setId(id);
        model.setScope(owner == null ? "SYSTEM" : "USER");
        model.setUserId(owner);
        model.setOrganizationId("org");
        model.setEnable(true);
        model.setModelName("fixture");
        model.setApiKey("synthetic");
        return model;
    }

    @Test
    void explicitAndPreferredChoicesUseOneQueryAndOnlyNewExplicitChoicesAreRemembered() {
        var preferred = candidate("current", "user");
        preferred.setPreferred(true);
        var selected = candidate("other", null);
        when(models.selectChatModel("org", "user", "other")).thenReturn(selected);
        when(models.selectChatModel("org", "user", null)).thenReturn(preferred);
        when(models.selectChatModel("org", "user", "missing")).thenReturn(selected);

        assertSame(selected, selector.selectForChat("user", "org", "other"));
        assertTrue(AgentModelSelector.shouldRemember(selected, "other"));
        assertSame(preferred, selector.selectForChat("user", "org", " "));
        assertFalse(AgentModelSelector.shouldRemember(preferred, null));
        assertFalse(AgentModelSelector.shouldRemember(preferred, "current"));
        assertSame(selected, selector.selectForChat("user", "org", "missing"));
        assertFalse(AgentModelSelector.shouldRemember(selected, "missing"));
        verify(models).selectChatModel("org", "user", "other");
        verify(models).selectChatModel("org", "user", null);
        verify(models).selectChatModel("org", "user", "missing");
        verifyNoMoreInteractions(models);
    }

    @Test
    void chatFailsClosedForInactiveForeignAndIncompleteResults() {
        var foreign = candidate("other-org", null);
        foreign.setOrganizationId("Org");
        var disabled = candidate("disabled", "user");
        disabled.setEnable(false);
        var incomplete = candidate("broken", null);
        incomplete.setApiKey(" ");
        var unknown = candidate("unknown", null);
        unknown.setScope("UNKNOWN");
        for (var rejected : List.of(foreign, disabled, incomplete, unknown, candidate("private", "User"))) {
            when(models.selectChatModel("org", "user", rejected.getId())).thenReturn(rejected);
            assertNull(selector.selectForChat("user", "org", rejected.getId()));
        }
    }

    @Test
    void noPreferenceAllowsOnlyAnAvailableSystemModelInTheSameOrganization() {
        var system = candidate("primary", null);
        var foreign = candidate("other-org", null);
        foreign.setOrganizationId("other");
        when(models.selectChatModel("org", "user", null)).thenReturn(system);
        assertSame(system, selector.selectForChat("user", "org", null));
        for (var rejected : List.of(candidate("private", "user"), foreign)) {
            when(models.selectChatModel("org", "user", null)).thenReturn(rejected);
            assertNull(selector.selectForChat("user", "org", null), rejected.getId());
        }
    }

    @Test
    void chatRequiresBothUserAndOrganization() {
        assertNull(selector.selectForChat("user", null, null));
        assertNull(selector.selectForChat("user", " ", null));
        assertNull(selector.selectForChat(" ", "org", "choice"));
        verifyNoInteractions(models);
    }

    @Test
    void chatProjectionRetainsModelInterceptorAndPreference() throws Throwable {
        var candidate = candidate("model", "user");
        candidate.setApiKey(AgentModelApiKeyConfig.encrypt("synthetic"));
        candidate.setPreferred(true);
        var query = Executor.class.getMethod("query", MappedStatement.class, Object.class, RowBounds.class, ResultHandler.class);
        var executor = Proxy.newProxyInstance(Executor.class.getClassLoader(), new Class<?>[]{Executor.class},
                (proxy, method, args) -> new ArrayList<>(List.of(candidate)));
        var interceptor = new MybatisInterceptor();
        interceptor.setInterceptorConfigList(AgentModelApiKeyConfig.agentModelConfigs());
        var rows = (List<?>) interceptor.intercept(new Invocation(executor, query, new Object[4]));
        var loaded = (AgentModelChatCandidate) rows.getFirst();
        assertEquals("synthetic", loaded.getApiKey());
        assertTrue(loaded.isPreferred());
    }

    @Test
    void legacyNegativeDailyLimitMeansUnlimited() {
        assertNull(AgentModelService.normalizeDailyLimit(BigDecimal.valueOf(-1)));
        assertEquals(BigDecimal.valueOf(10000),
                AgentModelService.normalizeDailyLimit(BigDecimal.valueOf(10000)));
    }
}
