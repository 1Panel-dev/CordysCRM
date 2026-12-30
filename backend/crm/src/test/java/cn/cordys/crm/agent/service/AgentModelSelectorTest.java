package cn.cordys.crm.agent.service;

import cn.cordys.crm.agent.config.AgentModelApiKeyConfig;
import cn.cordys.crm.agent.constants.AgentExecutionScene;
import cn.cordys.crm.agent.dto.AgentModelChatCandidate;
import cn.cordys.crm.agent.dto.AgentModelStrategyResponse;
import cn.cordys.crm.agent.mapper.ExtAgentModelMapper;
import cn.cordys.mybatis.interceptor.MybatisInterceptor;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.session.ResultHandler;
import org.apache.ibatis.session.RowBounds;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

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
    private final AgentModelStrategyService strategies = mock(AgentModelStrategyService.class);
    private final AgentModelSelector selector = new AgentModelSelector(models, strategies);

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
        verifyNoInteractions(strategies);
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
        verifyNoInteractions(strategies);
    }

    @Test
    void noPreferenceUsesTheChatStrategyAndNeverFallsBackToAnUnselectedPersonalModel() {
        strategy();
        var system = candidate("primary", null);
        when(models.selectSystemModel("org", List.of("primary", "secondary"))).thenReturn(system);
        assertSame(system, selector.selectForChat("user", "org", null));
        verify(models).selectChatModel("org", "user", null);

        when(models.selectSystemModel("org", List.of("primary", "secondary"))).thenReturn(candidate("private", "user"));
        assertNull(selector.selectForChat("user", "org", null));
    }

    @ParameterizedTest
    @EnumSource(AgentExecutionScene.class)
    void systemSelectionUsesTaskOverrideThenConfiguredOrderAndRequiresOrganization(AgentExecutionScene scene) {
        assertNull(selector.selectSystemModel(scene, null, null));
        assertNull(selector.selectSystemModel(scene, " ", null));
        assertNull(selector.selectForChat(" ", "org", "choice"));
        verifyNoInteractions(models, strategies);
        strategy();
        var selected = candidate("primary", null);
        var priority = scene == AgentExecutionScene.GENERAL_TASK
                ? List.of("override", "task") : List.of("override", "primary", "secondary");
        when(models.selectSystemModel("org", priority)).thenReturn(selected);
        assertSame(selected, selector.selectSystemModel(scene, "org", "override"));
        verify(strategies).forSelection("org");
        verifyNoMoreInteractions(strategies);
        verify(models).selectSystemModel("org", priority);
        verifyNoMoreInteractions(models);
    }

    private void strategy() {
        var strategy = new AgentModelStrategyResponse();
        strategy.setChatModels(List.of("", "primary", "secondary", "primary"));
        strategy.setTaskModels(List.of("task", "override"));
        when(strategies.forSelection("org")).thenReturn(strategy);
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
