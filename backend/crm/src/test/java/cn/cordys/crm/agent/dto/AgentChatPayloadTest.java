package cn.cordys.crm.agent.dto;

import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.dto.AgentChatRequest;
import cn.cordys.crm.agent.dto.AgentRunCreateRequest;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 验证页面上下文与 Cockpit 请求的序列化契约。
 */
class AgentChatPayloadTest {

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
