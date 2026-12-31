package cn.cordys.crm.agent.dto;

import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.domain.AgentModel;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 验证页面上下文与 Cockpit 请求的序列化契约。
 */
class AgentChatPayloadTest {

    @Test
    void leavesModelParametersToPi() {
        var model = new AgentModel();
        model.setId("model-id");
        model.setUpdateTime(42L);
        model.setEnable(true);
        model.setModelName("gateway-model");
        model.setApiUrl("https://gateway.example/v1");
        model.setApiKey("test-key");

        var run = AgentRunCreateRequest.from("chat", "request", "问题", model, null, true);
        var payload = JSON.parseToMap(JSON.toJSONString(run));
        assertEquals(Map.of("provider", "openai-compatible", "name", model.getModelName(),
                "baseUrl", model.getApiUrl()), payload.get("model"));
        assertEquals(model.getApiKey(), run.getModel().getApiKey());
    }

    @Test
    void preservesOptionalRichAnswerFlag() {
        var request = JSON.parseObject("{\"richAnswer\":true}", AgentChatRequest.class);
        assertTrue(request.isRichAnswer());
        var run = AgentRunCreateRequest.builder().message("查看").build();
        assertFalse(JSON.toJSONString(run).contains("richAnswer"));
        assertTrue(JSON.toJSONString(run.toBuilder().richAnswer(true).build()).contains("\"richAnswer\":true"));
    }

    @Test
    void readsNestedPageContext() {
        var request = JSON.parseObject("""
                {"context":{"page":"customer","viewId":"SELF","keyword":"示例",
                "listFilter":{"all":[{"name":"等级","operator":"IN","value":["普通"]}]},
                "references":[{"type":"customer","id":"12","name":"测试客户"}]}}
                """, AgentChatRequest.class);
        assertEquals("SELF", request.getContext().viewId());
        assertEquals("示例", request.getContext().keyword());
        assertEquals("等级", request.getContext().listFilter().all().getFirst().name());
        assertEquals("测试客户", request.getContext().references().getFirst().name());
    }
}
