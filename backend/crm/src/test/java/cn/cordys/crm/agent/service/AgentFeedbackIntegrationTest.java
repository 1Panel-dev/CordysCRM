package cn.cordys.crm.agent.service;

import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.dto.AgentFeedbackQueryRequest;
import cn.cordys.crm.agent.mapper.ExtAgentFeedbackMapper;
import cn.cordys.crm.base.BaseTest;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 通过真实权限链和 MySQL 校验反馈查询范围、筛选及流式导出。
 */
class AgentFeedbackIntegrationTest extends BaseTest {

    @Resource
    private JdbcTemplate jdbc;
    @Resource
    private ExtAgentFeedbackMapper mapper;

    @Test
    @Transactional
    void filtersAreSharedByPageStatsAndCsvAndOnlyRatedTurnsAreReadable() throws Exception {
        String marker = id();
        String keyword = marker + "%_";
        String rated = feedback(DEFAULT_ORGANIZATION_ID, "CODE,OTHER", "=" + keyword, 100);
        String prefix = """
                {"schemaVersion":2,"sequence":2,"actionId":"step","actionTitle":"查询明细","stage":"executing",
                "status":"FAILED","details":{"output":"无可用记录","raw":"内部"},"arguments":"内部"}""";
        String rich = JSON.toJSONString(List.of(Map.of("type", "text", "text", prefix + "回复", "answerLength", 2)));
        jdbc.update("update agent_message set content = ? where id = ?", rich, rated);
        feedback(DEFAULT_ORGANIZATION_ID, "CODE_FORMAT", keyword, 200);
        feedback(DEFAULT_ORGANIZATION_ID, "CODE", marker + "abc", 150);
        feedback(DEFAULT_ORGANIZATION_ID, "CODE", keyword, 201);
        String foreign = feedback("other", "CODE", keyword, 100);

        var filter = Map.of("keyword", keyword, "startTime", 100, "endTime", 200, "reason", "CODE",
                "timeZone", "America/New_York");
        requestPostWithOk("/agent-feedback/page", filter)
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].id").value(rated))
                .andExpect(jsonPath("$.data.list[0].reasons[1]").value("OTHER"))
                .andExpect(jsonPath("$.data.list[0].progress").doesNotExist())
                .andExpect(jsonPath("$.data.list[0].conversationTitle").value("标题"));
        requestPostWithOk("/agent-feedback/stats", filter)
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.counts.CODE").value(1))
                .andExpect(jsonPath("$.data.counts.CODE_FORMAT").value(1))
                .andExpect(jsonPath("$.data.counts.OTHER").value(1));
        requestGetWithOk("/agent-feedback/detail/{id}", rated)
                .andExpect(jsonPath("$.data.question").value("问题"))
                .andExpect(jsonPath("$.data.answer").value("回复"))
                .andExpect(jsonPath("$.data.progress[0].status").value("FAILED"))
                .andExpect(jsonPath("$.data.progress[0].details.output").value("无可用记录"))
                .andExpect(jsonPath("$.data.progress[0].details.raw").doesNotExist())
                .andExpect(jsonPath("$.data.progress[0].arguments").doesNotExist());

        String csv = mockMvc.perform(getPostRequestBuilder("/agent-feedback/export", filter))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(csv.startsWith("\uFEFF"));
        assertTrue(csv.contains("1969-12-31 19:00:00"));
        assertTrue(csv.contains("\"'=" + keyword + "\""));
        assertEquals(2L, csv.lines().count());
        assertFalse(csv.contains("回复"));
        assertFalse(csv.contains("查询明细"));

        var request = new AgentFeedbackQueryRequest();
        request.setKeyword(keyword);
        var restricted = mapper.page(request, DEFAULT_ORGANIZATION_ID, false);
        assertEquals(3, restricted.size());
        assertTrue(restricted.stream().allMatch(row -> row.conversationTitle() == null));
        assertNull(mapper.detail(foreign, DEFAULT_ORGANIZATION_ID));
        String run = jdbc.queryForObject("select run_id from agent_message where id = ?", String.class, rated);
        requestPostWithOk("/agent/chat/{runId}/feedback/cancel", Map.of(), run);
        assertNull(mapper.detail(rated, DEFAULT_ORGANIZATION_ID));
        requestPostWithOk("/agent-feedback/page", filter).andExpect(jsonPath("$.data.total").value(0));
    }

    private String feedback(String org, String reasons, String description, long time) {
        String conversation = id();
        String run = id();
        String rated = id();
        jdbc.update("""
                insert into agent_conversation
                (id, title, user_id, organization_id, create_time, update_time, create_user, update_user)
                values (?, '标题', 'admin', ?, 1, 1, 'admin', 'admin')
                """, conversation, org);
        jdbc.update("""
                insert into agent_message
                (id, role, run_id, conversation_id, content, organization_id, create_time, update_time,
                 create_user, update_user, helpful, feedback_reasons, feedback_description, feedback_time)
                values (?, 'USER', ?, ?, '问题', ?, 1, 1, 'admin', 'admin', null, null, null, null),
                       (?, 'ASSISTANT', ?, ?, '回复', ?, 1, 1, 'admin', 'admin', 0, ?, ?, ?)
                """, id(), run, conversation, org, rated, run, conversation, org, reasons, description, time);
        return rated;
    }

    private static String id() {
        return UUID.randomUUID().toString().replace("-", "");
    }
}
