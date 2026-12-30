package cn.cordys.crm.agent.chat;

import cn.cordys.common.handler.CompressedTextHandler;
import cn.cordys.common.mapper.ExtAgentWriteReceiptMapper;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.domain.AgentChatArchive;
import cn.cordys.crm.agent.domain.AgentChatDispatch;
import cn.cordys.crm.agent.dto.AgentActionRequest;
import cn.cordys.crm.agent.mapper.ExtAgentChatRequestMapper;
import cn.cordys.crm.agent.mapper.ExtAgentWriteActionMapper;
import cn.cordys.crm.base.BaseTest;
import jakarta.annotation.Resource;
import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentSnapshotCompressionIntegrationTest extends BaseTest {

    @Resource
    private ExtAgentChatRequestMapper requests;
    @Resource
    private ExtAgentWriteActionMapper actions;
    @Resource
    private ExtAgentWriteReceiptMapper receipts;
    @Resource
    private AgentActionService actionService;
    @Resource
    private JdbcTemplate jdbc;

    @Test
    @Transactional
    void compressesSnapshotsRestoresThemForApprovalAndClearsThemOnArchive() throws SQLException {
        String run = UUID.randomUUID().toString().replace("-", "");
        var key = new AgentChatDispatch.Key("org", "owner", run);
        String input = JSON.toJSONString(Map.of("message", "检查客户资料".repeat(256)));
        String policy = JSON.toJSONString(Map.of("version", 1, "modelId", "model", "modelName", "模型策略".repeat(256)));
        long now = System.currentTimeMillis();
        var row = new AgentChatDispatch();
        requests.register(key, run, input, policy, now, DigestUtils.sha256Hex(input), row);
        assertEquals(1, requests.claim(key, run, now, DigestUtils.sha256Hex(run)));

        var versions = new LinkedHashMap<String, Long>();
        for (int i = 0; i < 100; i++) {
            versions.put("customer-record-" + i, now);
        }
        String arguments = JSON.toJSONString(Map.of("module", "customer", "ids", versions.keySet()));
        String details = "客户详情".repeat(256);
        String preview = JSON.toJSONString(Map.of("title", "批量更新", "details", details));
        var item = new AgentActionRequest.Item("crm_record_batch_update", arguments, versions);
        var proposal = new AgentActionRequest(run, run, run, 1, "proposal", run, item.tool(), preview, List.of(item));
        var registered = actionService.register(proposal, run, key.userId(), key.organizationId());
        String writeId = registered.writeId();
        String targets = JSON.toJSONString(versions);

        // 绕过 MyBatis 直接核对库内字节数，防止只验证到读写一致却没有实际压缩。
        var stored = snapshots(writeId);
        Map.of("input_snapshot", input, "policy_snapshot", policy, "preview", preview,
                "arguments_json", arguments, "target_versions", targets).forEach((column, plain) -> {
            String value = assertInstanceOf(String.class, stored.get(column), column);
            assertTrue(!value.isEmpty() && value.getBytes(UTF_8).length < plain.getBytes(UTF_8).length, column);
        });
        assertEquals(arguments, CompressedTextHandler.decode(stored.get("arguments_json")));

        var archive = new AgentChatArchive(row.getRegistrationSeq(), now + 60_000, 0, key.organizationId(),
                key.userId(), key.requestId(), run, 1, run);
        var snapshot = requests.archiveInput(archive, run, archive.archiveDueAt());
        assertEquals(1, snapshot.getInputVersion());
        assertEquals(DigestUtils.sha256Hex(input), snapshot.getInputDigest());
        assertEquals(input, snapshot.getInputSnapshot());
        assertEquals(policy, snapshot.getPolicySnapshot());
        assertEquals(preview, actions.preview(run, key.userId(), key.organizationId(), run, writeId,
                registered.previewVersion(), registered.expiresAt(), now).content());
        var interaction = Map.of("interactionId", run, "writeId", writeId, "type", "confirmation",
                "previewVersion", registered.previewVersion(), "expiresAt", registered.expiresAt(),
                "title", "批量更新", "description", details);
        assertTrue(actionService.visible(interaction, run, key.userId(), key.organizationId()));
        assertFalse(actionService.visible(interaction, run, "another-user", key.organizationId()));
        var action = actions.find(run, key.userId(), key.organizationId());
        assertEquals(1, actions.decide(action, "CONFIRMED", now));
        assertFalse(actionService.visible(interaction, run, key.userId(), key.organizationId()));
        assertEquals(targets, receipts.lockItem(key.organizationId(), key.userId(), writeId, 0).targetVersions());

        assertTrue(requests.archive(key, run, run, now) > 0);
        snapshots(writeId).forEach((column, value) -> assertNull(value, column));
        assertNull(receipts.lockItem(key.organizationId(), key.userId(), writeId, 0));
    }

    private Map<String, Object> snapshots(String writeId) {
        return jdbc.queryForMap("""
                select r.input_snapshot, r.policy_snapshot, a.preview, i.arguments_json, i.target_versions
                from agent_chat_request r
                join agent_chat_action a on a.registration_seq = r.registration_seq
                join agent_chat_action_item i on i.write_id = a.write_id
                where a.write_id = ? and i.item_no = 0
                """, writeId);
    }
}
