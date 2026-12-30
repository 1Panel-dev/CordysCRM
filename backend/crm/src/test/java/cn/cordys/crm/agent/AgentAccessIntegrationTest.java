package cn.cordys.crm.agent;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.security.AgentIdentityFilter;
import cn.cordys.common.security.ApiKeyHandler;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.chat.AgentConversationService;
import cn.cordys.crm.agent.chat.ChatRecordCollector;
import cn.cordys.crm.agent.domain.AgentTask;
import cn.cordys.crm.agent.dto.AgentModelOption;
import cn.cordys.crm.agent.dto.AgentModelRequest;
import cn.cordys.crm.agent.dto.AgentTaskQueryRequest;
import cn.cordys.crm.agent.dto.AgentTaskRequest;
import cn.cordys.crm.agent.dto.ModelTokenUsage;
import cn.cordys.crm.agent.excel.AgentTermExcelRow;
import cn.cordys.crm.agent.mapper.ExtAgentModelMapper;
import cn.cordys.crm.agent.service.AgentModelSelector;
import cn.cordys.crm.agent.service.AgentTermService;
import cn.cordys.crm.base.BaseTest;
import cn.cordys.crm.system.domain.UserKey;
import cn.cordys.security.SessionConstants;
import cn.idev.excel.FastExcelFactory;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.LinkedMultiValueMap;

import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 使用当前 CRM 的真实过滤链、权限、密钥表和模型映射，覆盖不安装扩展时的运行入口。
 */
class AgentAccessIntegrationTest extends BaseTest {

    @Resource
    private AgentModelSelector models;
    @Resource
    private ExtAgentModelMapper modelMapper;

    @Resource
    private AgentTermService terms;
    @Resource
    private JdbcTemplate jdbc;

    @Resource
    private AgentConversationService conversations;

    /** 已登记的 Quartz 任务持有 Bean 名和方法签名，不能随 Java 包名变化。 */
    @Test
    void persistedQuartzTargetsRemainCallable(@Autowired ApplicationContext context) throws NoSuchMethodException {
        var runner = context.getBean("agentTaskRunner");
        assertEquals(void.class, runner.getClass().getMethod("run", String.class).getReturnType());
        for (String name : List.of("agentEventTriggerJob", "agentAiSuggestionJob")) {
            assertEquals(void.class, context.getBean(name).getClass().getMethod("scan").getReturnType());
        }
    }

    @Test
    @Transactional
    void partialUsageIsArchivedOnceWithTheSameTokenTotalAsTheAnswer() {
        String runId = UUID.randomUUID().toString().replace("-", "");
        String conversationId = UUID.randomUUID().toString().replace("-", "");
        var record = new ChatRecordCollector(runId, conversationId, "问题", "admin", null, null);
        record.setRunId(runId);
        record.setModelId("chosen");
        record.collectUsage(ModelTokenUsage.builder().inputTokens(8L).build());
        conversations.prepareConversation(conversationId, record.getUserMessage(), "admin", DEFAULT_ORGANIZATION_ID);
        record.completeAnswer(Map.of(), "回答");
        assertTrue(conversations.saveHistory(record, "admin", DEFAULT_ORGANIZATION_ID));
        assertFalse(conversations.saveHistory(record, "admin", DEFAULT_ORGANIZATION_ID));
        assertEquals(8L, jdbc.queryForObject("""
                SELECT total_tokens FROM agent_message WHERE run_id = ? AND role = 'ASSISTANT'
                """, Long.class, runId));
        assertEquals(8L, jdbc.queryForObject("""
                SELECT total_tokens FROM agent_model_usage
                WHERE run_id = ? AND model_id = 'chosen' AND output_tokens = 0 AND success_count = 1
                """, Long.class, runId));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM agent_model_usage WHERE run_id = ?", Integer.class, runId));
    }

    @Test
    void disabledCronNeedsNoModelAndEventTaskStatusIsIdempotent() throws Exception {
        var task = new AgentTaskRequest();
        task.setName("synthetic-" + UUID.randomUUID());
        task.setTriggerType("cron");
        task.setEnable(false);
        task.setConfirmationLevel("ask");
        requestPostWithOk("/agent-task/add", task);
        String id = jdbc.queryForObject("SELECT id FROM agent_task WHERE name = ? AND organization_id = ?",
                String.class, task.getName(), DEFAULT_ORGANIZATION_ID);
        try {
            task.setId(id);
            task.setTriggerType("event");
            requestPostWithOk("/agent-task/update", task);
            var page = new AgentTaskQueryRequest();
            page.setCurrent(1);
            page.setPageSize(10);
            page.setKeyword(task.getName());
            var tasks = getPageResult(requestPostWithOkAndReturn("/agent-task/page", page), AgentTask.class);
            assertEquals("event", tasks.getList().getFirst().getTriggerType());
            for (boolean enable : List.of(true, true, false, false)) {
                putStatus("/agent-task", id, enable);
                requestGetWithOk("/agent-task/get/{id}", id).andExpect(jsonPath("$.data.enable").value(enable));
            }
        } finally {
            jdbc.update("DELETE FROM agent_task WHERE id = ?", id);
        }
    }

    @Test
    void previewAndImportValidateTheSameWorkbookWithoutWritingDuringPreview() throws Exception {
        String catalog = UUID.randomUUID().toString().replace("-", "");
        var row = new AgentTermExcelRow();
        row.setStandardTerm("synthetic");
        var invalid = new AgentTermExcelRow();
        invalid.setAlsoCalled("missing standard term");
        var output = new ByteArrayOutputStream();
        FastExcelFactory.write(output, AgentTermExcelRow.class).sheet().doWrite(List.of(row, invalid));
        var file = new MockMultipartFile("file", "terms.xlsx", null, output.toByteArray());
        jdbc.update("""
                INSERT INTO agent_term_catalog
                (id, name, organization_id, create_user, update_user, create_time, update_time)
                VALUES (?, ?, ?, 'admin', 'admin', 1, 1)
                """, catalog, catalog, DEFAULT_ORGANIZATION_ID);
        try {
            var parts = new LinkedMultiValueMap<String, Object>();
            parts.add("request", JSON.toJSONString(Map.of("catalogId", catalog)));
            parts.add("file", file);
            requestMultipart("/agent-term/import/pre-check", parts)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.successCount").value(1))
                    .andExpect(jsonPath("$.data.failCount").value(1));
            assertThrows(GenericException.class, () -> terms.importTerms(file, catalog, "admin", "foreign"));
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM agent_term WHERE catalog_id = ?", Integer.class, catalog));
            requestMultipart("/agent-term/import", parts)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.successCount").value(1))
                    .andExpect(jsonPath("$.data.failCount").value(1));
            assertEquals("synthetic", jdbc.queryForObject(
                    "SELECT standard_term FROM agent_term WHERE catalog_id = ? AND organization_id = ?",
                    String.class, catalog, DEFAULT_ORGANIZATION_ID));
            String termId = jdbc.queryForObject("SELECT id FROM agent_term WHERE catalog_id = ?", String.class, catalog);
            for (boolean enable : List.of(true, false, false)) {
                putStatus("/agent-term", termId, enable);
                requestGetWithOk("/agent-term/get/{id}", termId).andExpect(jsonPath("$.data.enable").value(enable));
            }
            mockMvc.perform(authenticated(delete("/agent-term/delete/{id}", termId))).andExpect(status().isOk());
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM agent_term WHERE id = ?", Integer.class, termId));
        } finally {
            jdbc.update("DELETE FROM agent_term WHERE catalog_id = ?", catalog);
            jdbc.update("DELETE FROM agent_term_catalog WHERE id = ?", catalog);
        }
    }

    @Test
    void personalKeyCanReadChatModelsAndIdentityUntilRevoked() throws Exception {
        var existing = getResultDataArray(requestGetWithOkAndReturn("/user/api/key/list"), UserKey.class)
                .stream().map(UserKey::getId).collect(Collectors.toSet());
        requestGetWithOk("/user/api/key/add");
        var key = getResultDataArray(requestGetWithOkAndReturn("/user/api/key/list"), UserKey.class)
                .stream().filter(item -> !existing.contains(item.getId())).findFirst().orElseThrow();
        try {
            mockMvc.perform(get(AgentIdentityFilter.PATH)
                            .header(ApiKeyHandler.ACCESS_KEY, key.getAccessKey())
                            .header(ApiKeyHandler.SECRET_KEY, key.getSecretKey()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.id").value("admin"));
            mockMvc.perform(get("/agent/chat/models").header("Organization-Id", DEFAULT_ORGANIZATION_ID)
                            .header(ApiKeyHandler.ACCESS_KEY, key.getAccessKey())
                            .header(ApiKeyHandler.SECRET_KEY, key.getSecretKey()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data").isArray());
            requestGetWithOk("/user/api/key/disable/{id}", key.getId());
            mockMvc.perform(get(AgentIdentityFilter.PATH)
                            .header(ApiKeyHandler.ACCESS_KEY, key.getAccessKey())
                            .header(ApiKeyHandler.SECRET_KEY, key.getSecretKey()))
                    .andExpect(status().isUnauthorized());
        } finally {
            requestGetWithOk("/user/api/key/delete/{id}", key.getId());
        }
    }

    @Test
    void modelQueriesHonorConfiguredOrderExplicitChoiceAndPreference() {
        String org = UUID.randomUUID().toString().replace("-", "");
        String older = UUID.randomUUID().toString().replace("-", "");
        String newer = UUID.randomUUID().toString().replace("-", "");
        String personal = UUID.randomUUID().toString().replace("-", "");
        try {
            jdbc.update("""
                    INSERT INTO agent_model
                    (id, display_name, model_name, api_key, organization_id, create_time, update_time,
                     create_user, update_user, scope, user_id)
                    VALUES (?, 'old', 'old', 'fixture', ?, 1, 1, 'admin', 'admin', 'SYSTEM', NULL),
                           (?, 'new', 'new', 'fixture', ?, 2, 2, 'admin', 'admin', 'SYSTEM', NULL),
                           (?, 'personal', 'personal', 'fixture', ?, 3, 3, 'admin', 'admin', 'USER', 'admin')
                    """, older, org, newer, org, personal, org);
            assertEquals(older, modelMapper.selectSystemModel(org, List.of()).getId());
            var priority = List.of(personal, newer, older);
            assertEquals(newer, modelMapper.selectSystemModel(org, priority).getId());
            assertEquals(older, models.selectForChat("admin", org, older).getId());
            assertEquals(personal, models.selectForChat("admin", org, "unavailable").getId());
            assertEquals(newer, models.selectForChat("other", org, personal).getId());
            modelMapper.saveLastSelectedModel(org, "admin", older, 1L);
            assertEquals(older, models.selectForChat("admin", org, null).getId());
            jdbc.update("UPDATE agent_model SET enable = 0 WHERE id = ?", newer);
            assertEquals(older, modelMapper.selectSystemModel(org, priority).getId());
        } finally {
            jdbc.update("DELETE FROM agent_user_model_preference WHERE organization_id = ?", org);
            jdbc.update("DELETE FROM agent_model WHERE organization_id = ?", org);
        }
    }

    @Test
    void personalModelIsUsableButSecretsStayOutOfChatOptions() throws Exception {
        AgentModelRequest request = new AgentModelRequest();
        request.setDisplayName("test-" + UUID.randomUUID());
        request.setModelName("synthetic");
        request.setProvider("openai");
        request.setApiKey("synthetic-model-key");
        request.setEnable(true);
        requestPostWithOk("/agent-personal-model/add", request);
        var options = getResultDataArray(requestGetWithOkAndReturn("/agent/chat/models"), AgentModelOption.class);
        String id = options.stream().filter(item -> request.getDisplayName().equals(item.getName()))
                .findFirst().orElseThrow().getId();
        try {
            requestGetWithOk("/agent/chat/models").andExpect(jsonPath("$.data[*].apiKey").doesNotExist());
            var candidate = models.selectForChat("admin", DEFAULT_ORGANIZATION_ID, id);
            assertEquals(id, candidate.getId());
            assertEquals(request.getApiKey(), candidate.getApiKey());
            var otherUser = models.selectForChat("other", DEFAULT_ORGANIZATION_ID, id);
            var otherOrg = models.selectForChat("admin", "other", id);
            assertTrue(otherUser == null || !id.equals(otherUser.getId()));
            assertTrue(otherOrg == null || !id.equals(otherOrg.getId()));
            requestGetWithOk("/agent-personal-model/get/{id}", id)
                    .andExpect(jsonPath("$.data.apiKey").value("synt****ey"));
            requestGetWithOk("/user-model/get/{id}", id).andExpect(jsonPath("$.data.id").value(id));
            for (boolean enable : List.of(false, false, true, true)) {
                putStatus("/agent-personal-model", id, enable);
                assertEquals(enable, jdbc.queryForObject("SELECT enable FROM agent_model WHERE id = ?", Boolean.class, id));
            }
            assertEquals(request.getApiKey(), models.selectForChat("admin", DEFAULT_ORGANIZATION_ID, id).getApiKey());
        } finally {
            mockMvc.perform(authenticated(delete("/agent-personal-model/delete/{id}", id))).andExpect(status().isOk());
        }
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM agent_model WHERE id = ?", Integer.class, id));
    }

    private void putStatus(String resource, String id, boolean enable) throws Exception {
        mockMvc.perform(authenticated(put(resource + "/status/{id}", id))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.toJSONString(Map.of("enable", enable))))
                .andExpect(status().isOk());
    }

    private MockHttpServletRequestBuilder authenticated(MockHttpServletRequestBuilder builder) {
        return builder.header(SessionConstants.HEADER_TOKEN, adminAuthInfo.getSessionId())
                .header(SessionConstants.CSRF_TOKEN, adminAuthInfo.getCsrfToken())
                .header("Organization-Id", DEFAULT_ORGANIZATION_ID);
    }
}
