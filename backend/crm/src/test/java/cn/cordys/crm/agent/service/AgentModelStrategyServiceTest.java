package cn.cordys.crm.agent.service;

import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.util.Translator;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.agent.domain.AgentModelStrategy;
import cn.cordys.crm.agent.dto.AgentModelStrategyRequest;
import cn.cordys.crm.agent.mapper.ExtAgentModelMapper;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AgentModelStrategyServiceTest {

    @Mock
    private BaseMapper<AgentModelStrategy> strategies;
    @Mock
    private ExtAgentModelMapper models;
    @InjectMocks
    private AgentModelStrategyService service;

    @Test
    void onlyTheDefaultOrganizationReusesTheLegacyKeyAndOthersReceiveEmptyDefaults() {
        assertEquals("default", service.get(OrganizationContext.DEFAULT_ORGANIZATION_ID).getId());
        var other = service.get("default");
        assertNotEquals("default", other.getId());
        assertNotEquals(other.getId(), service.get("DEFAULT").getId());
        assertEquals(other.getId(), service.get("default").getId());
        assertEquals(List.of(""), other.getChatModels());
        assertEquals(List.of(""), other.getTaskModels());
        assertTrue(other.getFallback());
        verifyNoInteractions(models);
    }

    @Test
    void internalRoutingReadsOnlyTheSelectedOrganizationsStrategy() {
        var row = new AgentModelStrategy();
        row.setChatModels(",main,backup,,");
        row.setTaskModels("task,task");
        row.setFallback(false);
        when(strategies.selectByPrimaryKey("default")).thenReturn(row);

        var response = service.forSelection(OrganizationContext.DEFAULT_ORGANIZATION_ID);

        assertEquals(List.of("", "main", "backup", "", ""), response.getChatModels());
        assertEquals(List.of("task", "task"), response.getTaskModels());
        assertFalse(response.getFallback());
        verifyNoInteractions(models);
    }

    @Test
    void invalidScopeAndMalformedSlotsCannotReachPersistence() {
        var input = request(List.of(""));
        assertThrows(GenericException.class, () -> service.get(null));
        assertThrows(GenericException.class, () -> service.update(input, " "));
        assertThrows(GenericException.class, () -> service.update(input, "a".repeat(33)));
        for (var ids : List.of(List.of("a,b"), List.of("   "), List.of("a".repeat(33)),
                Arrays.asList("model", null), Collections.nCopies(31, "a".repeat(32)))) {
            assertThrows(GenericException.class, () -> service.update(request(ids), "org"));
        }
        input.setFallback(null);
        assertThrows(GenericException.class, () -> service.update(input, "org"));
        verifyNoInteractions(strategies, models);
    }

    @Test
    void unownedModelsCannotBeSavedAndPreviousValuesAreFilteredFromLogs() {
        String org = OrganizationContext.DEFAULT_ORGANIZATION_ID;
        var stored = new AgentModelStrategy();
        stored.setId("default");
        stored.setChatModels("private,owned,foreign");
        when(strategies.selectByPrimaryKey("default")).thenReturn(stored);
        when(models.selectStrategyModelIds(org, Set.of("private", "owned", "foreign"))).thenReturn(Set.of("owned"));

        try (var translator = mockStatic(Translator.class)) {
            translator.when(() -> Translator.get("log.modelStrategy")).thenReturn("模型策略");
            assertThrows(GenericException.class, () -> service.update(request(List.of("private")), org));
            assertThrows(GenericException.class, () -> service.update(request(List.of("foreign")), org));
            verify(strategies, never()).updateById(any());

            OperationLogContext.putEmptySpan();
            try {
                service.update(request(List.of("owned", "")), org);
                var log = OperationLogContext.getContext();
                assertEquals("default", log.getResourceId());
                assertEquals(",owned,", ((AgentModelStrategy) log.getOriginalValue()).getChatModels());
                assertEquals("owned,", ((AgentModelStrategy) log.getModifiedValue()).getChatModels());
            } finally {
                OperationLogContext.clear();
            }
        }
    }

    private static AgentModelStrategyRequest request(List<String> chatModels) {
        var request = new AgentModelStrategyRequest();
        request.setChatModels(chatModels);
        request.setFallback(false);
        return request;
    }
}
