package cn.cordys.crm.agent;

import cn.cordys.common.exception.GenericException;
import cn.cordys.crm.agent.constants.AgentExecutionScene;
import cn.cordys.crm.agent.dto.AgentModelStrategyRequest;
import cn.cordys.crm.agent.dto.AgentModelStrategyResponse;
import cn.cordys.crm.agent.service.AgentModelSelector;
import cn.cordys.crm.agent.service.AgentModelStrategyService;
import cn.cordys.crm.base.BaseTest;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 在真实策略表中验证旧数据、组织隔离与路由优先级。测试结束回滚默认策略及所有模型。
 */
@Transactional
class AgentModelStrategyIntegrationTest extends BaseTest {

    private static final String API = "/agent-model-strategy";

    @Resource
    private JdbcTemplate jdbc;
    @Resource
    private AgentModelStrategyService strategies;
    @Resource
    private AgentModelSelector selector;

    @Test
    void legacySettingsRemainPrivateAndEachOrganizationRoutesItsOwnOrderedCandidates() throws Exception {
        String org = id();
        String primary = model(DEFAULT_ORGANIZATION_ID, "SYSTEM", true);
        String disabled = model(DEFAULT_ORGANIZATION_ID, "SYSTEM", false);
        String personal = model(DEFAULT_ORGANIZATION_ID, "USER", true);
        String first = model(org, "SYSTEM", true);
        String second = model(org, "SYSTEM", true);
        jdbc.update("DELETE FROM agent_model_strategy WHERE id = 'default'");
        jdbc.update("""
                INSERT INTO agent_model_strategy (id, chat_models, task_models, fallback)
                VALUES ('default', ?, ?, false)
                """, String.join(",", first, primary, personal, disabled, ""), primary);

        var legacy = getResultData(requestGetWithOkAndReturn(API + "/get"), AgentModelStrategyResponse.class);
        assertEquals("default", legacy.getId());
        assertEquals(List.of("", primary, "", disabled, ""), legacy.getChatModels());
        assertEquals(List.of(primary), legacy.getTaskModels());
        assertFalse(legacy.getFallback());

        var empty = strategies.get(org);
        assertNotEquals(legacy.getId(), empty.getId());
        assertEquals(List.of(""), empty.getChatModels());
        assertTrue(empty.getFallback());
        var request = new AgentModelStrategyRequest();
        request.setChatModels(List.of("", second, first, second, ""));
        request.setTaskModels(List.of(first, second, ""));
        request.setFallback(false);
        strategies.update(request, org);
        var other = strategies.get(org);
        assertEquals(request.getChatModels(), other.getChatModels());
        assertEquals(request.getTaskModels(), other.getTaskModels());
        assertFalse(other.getFallback());
        assertEquals(second, selector.selectSystemModel(AgentExecutionScene.CHAT, org, null).getId());
        assertEquals(first, selector.selectSystemModel(AgentExecutionScene.GENERAL_TASK, org, null).getId());
        assertEquals(legacy, strategies.get(DEFAULT_ORGANIZATION_ID));

        request.setChatModels(List.of("", disabled, primary, ""));
        request.setTaskModels(List.of(""));
        request.setFallback(true);
        requestPostWithOk(API + "/update", request);
        requestPostWithOk(API + "/config", request);
        var updated = strategies.get(DEFAULT_ORGANIZATION_ID);
        assertEquals(request.getChatModels(), updated.getChatModels());
        assertEquals(List.of(""), updated.getTaskModels());
        assertTrue(updated.getFallback());
        assertEquals(primary, selector.selectSystemModel(AgentExecutionScene.CHAT, DEFAULT_ORGANIZATION_ID, null).getId());
        assertEquals(other, strategies.get(org));

        request.setTaskModels(List.of(first));
        assertThrows(GenericException.class, () -> strategies.update(request, DEFAULT_ORGANIZATION_ID));
        assertEquals(updated, strategies.get(DEFAULT_ORGANIZATION_ID));
    }

    private String model(String orgId, String scope, boolean enabled) {
        String modelId = id();
        jdbc.update("""
                INSERT INTO agent_model
                (id, display_name, model_name, api_key, organization_id, create_time, update_time,
                 create_user, update_user, scope, user_id, enable)
                VALUES (?, 'test', 'test', 'fixture', ?, 1, 1, 'admin', 'admin', ?, ?, ?)
                """, modelId, orgId, scope, "USER".equals(scope) ? "admin" : null, enabled);
        return modelId;
    }

    private static String id() {
        return UUID.randomUUID().toString().replace("-", "");
    }
}
