package cn.cordys.crm.agent.chat;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.constants.AgentFeedbackReason;
import cn.cordys.crm.agent.domain.AgentChatDispatch;
import cn.cordys.crm.agent.domain.AgentChatDispatch.Key;
import cn.cordys.crm.agent.mapper.ExtAgentChatRequestMapper;
import cn.cordys.crm.base.BaseTest;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentFeedbackWriteIntegrationTest extends BaseTest {
    @Resource
    private AgentConversationService conversations;
    @Resource
    private JdbcTemplate jdbc;
    @Resource
    private ExtAgentChatRequestMapper requests;

    @Test
    @Transactional
    void scopesFeedbackToOneAnswerAndRemovesLocalFieldsWhenChangedOrCancelled() {
        String id = UUID.randomUUID().toString().replace("-", "");
        String run = "Run" + id.substring(3);
        String user = "owner";
        String org = "org";
        var key = new Key(org, user, "next");
        var turn = new ChatRecordCollector(id, id, "问题", user, null, null);
        turn.setRunId(run);
        turn.completeAnswer(Map.of(), "回答");
        conversations.prepareConversation(id, "问题", user, org);
        assertTrue(conversations.saveHistory(turn, user, org));
        var feedback = new AgentFeedback(List.of(AgentFeedbackReason.OTHER), "本地补充说明");
        assertThrows(GenericException.class, () -> conversations.feedback(run, false, feedback, "Owner", org));
        assertThrows(GenericException.class, () -> conversations.feedback(run, false, feedback, user, "Org"));
        assertThrows(GenericException.class,
                () -> conversations.feedback(run.toLowerCase(), false, feedback, user, org));
        assertEquals(0, jdbc.queryForObject(
                "select count(*) from agent_message where run_id = ? and helpful is not null", Integer.class, run));
        for (Boolean replacement : new Boolean[]{true, null}) {
            conversations.feedback(run, false, feedback, user, org);
            assertEquals(feedback.reasons(), conversations.previousFeedbackReasons(id, key, 1));
            assertEquals(1, jdbc.queryForObject("""
                    select count(*) from agent_message where run_id = ? and role = 'ASSISTANT'
                    and helpful = 0 and feedback_reasons = 'OTHER' and feedback_description = ?
                    and feedback_time > 0 and feedback_time = update_time
                    """, Integer.class, run, feedback.description()));
            var history = conversations.getHistory(id, user, org);
            assertFalse(JSON.toJSONString(history).contains(feedback.description()));
            conversations.feedback(run, replacement, AgentFeedback.EMPTY, user, org);
            assertTrue(conversations.previousFeedbackReasons(id, key, 1).isEmpty());
            assertEquals(replacement, jdbc.queryForObject("""
                    select helpful from agent_message where run_id = ? and role = 'ASSISTANT'
                    and feedback_reasons is null and feedback_description is null and feedback_time is null
                    """, Boolean.class, run));
        }
    }

    @Test
    @Transactional
    void usesOnlyImmediatePredecessorInRegistrationOrderWithinTheSameConversationAndOwner() {
        String id = "C" + UUID.randomUUID().toString().replace("-", "").substring(1);
        var key = new Key("org", "owner", id);
        conversations.prepareConversation(id, "问题", key.userId(), key.organizationId());
        // 旧消息时间较新，另一条反馈更新时间也更晚，均不能改变登记序号决定的对话顺序。
        jdbc.update("""
                insert into agent_message
                (id, role, run_id, conversation_id, organization_id, create_user, update_user,
                 registration_seq, create_time, update_time, helpful, feedback_reasons)
                values (?, 'ASSISTANT', 'r0', ?, 'org', 'owner', 'owner', null, 1000, 1000, 0, 'CODE'),
                       (?, 'ASSISTANT', 'r1', ?, 'org', 'owner', 'owner', 10, 200, 900, 0, 'CONTEXT,OTHER'),
                       (?, 'ASSISTANT', 'r2', ?, 'org', 'owner', 'owner', 11, 100, 100, null, null),
                       (?, 'ASSISTANT', 'r3', ?, 'org', 'owner', 'owner', 12, 90, 110, 0, null)
                """, "a" + id.substring(1), id, "b" + id.substring(1), id, "d" + id.substring(1), id,
                "e" + id.substring(1), id);
        assertEquals(List.of(AgentFeedbackReason.CODE), conversations.previousFeedbackReasons(id, key, 10));
        assertEquals(List.of(AgentFeedbackReason.CONTEXT, AgentFeedbackReason.OTHER),
                conversations.previousFeedbackReasons(id, key, 11));
        assertTrue(conversations.previousFeedbackReasons(id, key, 12).isEmpty());
        assertTrue(conversations.previousFeedbackReasons(id, key, 13).isEmpty());
        assertTrue(conversations.previousFeedbackReasons(id.toLowerCase(), key, 11).isEmpty());
        assertTrue(conversations.previousFeedbackReasons(id, new Key("Org", "owner", id), 11).isEmpty());
        assertTrue(conversations.previousFeedbackReasons(id, new Key("org", "Owner", id), 11).isEmpty());
    }

    @Test
    @Transactional
    void skipsEarlierFeedbackWhenThePreviousTurnHasNotBeenArchived() {
        String id = UUID.randomUUID().toString().replace("-", "");
        var key = new Key("org", "owner", id);
        conversations.prepareConversation(id, "问题", key.userId(), key.organizationId());
        var turn = new ChatRecordCollector(id, id, "第一轮", key.userId(), null, null);
        turn.setRunId(id);
        turn.completeAnswer(Map.of(), "回复");
        assertTrue(conversations.saveHistory(turn, key.userId(), key.organizationId()));
        var rating = new AgentFeedback(List.of(AgentFeedbackReason.CODE), null);
        conversations.feedback(id, false, rating, key.userId(), key.organizationId());
        var pending = new AgentChatDispatch();
        requests.register(key, id, "{}", "{}", 1, "digest", pending);
        long seq = pending.getRegistrationSeq();
        assertEquals(rating.reasons(), conversations.previousFeedbackReasons(id, key, seq));
        assertTrue(conversations.previousFeedbackReasons(id, key, seq + 1).isEmpty());
    }
}
