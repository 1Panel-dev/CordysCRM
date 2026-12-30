package cn.cordys.crm.agent.chat;

import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.constants.AgentFeedbackReason;
import cn.cordys.crm.agent.dto.AgentMessageContentPart;
import cn.cordys.crm.agent.service.AgentFeedbackService;
import cn.cordys.crm.base.BaseTest;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 直接核对 MySQL 中的实际字节数，再通过业务读取路径验证还原结果。
 */
@Transactional
class AgentContentCompressionIntegrationTest extends BaseTest {

    @Resource
    private JdbcTemplate jdbc;
    @Resource
    private AgentConversationService conversations;
    @Resource
    private AgentFeedbackService feedback;

    @Test
    void historyReadsLegacyTextAlongsideCompressedMessagesAndFeedbackRestoresBothSides() {
        String id = IDGenerator.nextStr();
        String question = "请汇总客户跟进情况🔍".repeat(300);
        String answer = "已完成客户回访，等待确认。✅".repeat(300);
        var turn = new ChatRecordCollector(id, id, question, "owner", null, null);
        turn.setRunId(id);
        turn.appendFrame(AgentChatEventAdapter.runFrame(id, id, null).data());
        turn.completeAnswer(Map.of("richAnswer", true, "text", answer), answer);
        conversations.prepareConversation(id, question, "owner", "org");
        assertTrue(conversations.saveHistory(turn, "owner", "org"));

        String legacy = "历史明文".repeat(300);
        jdbc.update("""
                insert into agent_message
                (id, role, run_id, conversation_id, content, organization_id, create_user, update_user,
                 create_time, update_time)
                values (?, 'USER', ?, ?, ?, 'org', 'owner', 'owner', 1, 1)
                """, IDGenerator.nextStr(), IDGenerator.nextStr(), id, legacy);
        var messages = conversations.getHistory(id, "owner", "org").getMessages();
        assertEquals(3, messages.size());
        assertEquals(legacy, messages.getFirst().getContent());
        var text = AgentMessageContentPart.builder().type("text").text(question).build();
        String input = JSON.toJSONString(List.of(text));
        assertEquals(input, messages.get(1).getContent());
        assertEquals(turn.getAssistantReply(), messages.getLast().getContent());
        assertCompressed(messages.get(1).getId(), input);
        assertCompressed(messages.getLast().getId(), turn.getAssistantReply());

        var rating = new AgentFeedback(List.of(AgentFeedbackReason.CODE), null);
        conversations.feedback(id, false, rating, "owner", "org");
        var detail = feedback.getDetail(messages.getLast().getId(), "org");
        assertEquals(question, detail.question());
        assertEquals(answer, detail.answer());
    }

    private void assertCompressed(String id, String plain) {
        Integer bytes = jdbc.queryForObject("select octet_length(content) from agent_message where id = ?",
                Integer.class, id);
        assertTrue(bytes != null && bytes > 0 && bytes < plain.getBytes(StandardCharsets.UTF_8).length);
    }
}
