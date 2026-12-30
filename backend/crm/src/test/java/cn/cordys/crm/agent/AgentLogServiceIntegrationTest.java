package cn.cordys.crm.agent;

import cn.cordys.common.dto.JsonDifferenceDTO;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.agent.service.AgentLogService;
import cn.cordys.crm.base.BaseTest;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

@Transactional
class AgentLogServiceIntegrationTest extends BaseTest {

    @Resource
    private AgentLogService logs;
    @Resource
    private JdbcTemplate jdbc;

    @Test
    void resolvesOnlyCurrentOrganizationSystemNamesWithoutDecryptingKeys() {
        String org = id();
        String first = model(org, "SYSTEM", "First");
        String second = model(org, "SYSTEM", " ");
        String personal = model(org, "USER", "Personal");
        String foreign = model(id(), "SYSTEM", "Foreign");
        String catalog = catalog(org);
        String otherCatalog = catalog(id());
        var chat = diff("chatModels", first + ",," + second + ",", second + "," + first + "," + second);
        var task = diff("taskModels", personal, foreign);
        var single = diff("applicableModel", null, first);
        var term = diff("catalogId", catalog, otherCatalog);

        logs.handleLogField(List.of(chat, task, single, term), org);
        assertEquals("First, —, model-id, —", chat.getOldValueName());
        assertEquals("model-id, First, model-id", chat.getNewValueName());
        assertEquals(personal, task.getOldValueName());
        assertEquals(foreign, task.getNewValueName());
        assertNull(single.getOldValueName());
        assertEquals("First", single.getNewValueName());
        assertEquals("Category", term.getOldValueName());
        assertEquals(otherCatalog, term.getNewValueName());

        logs.handleLogField(List.of(single, term), " ");
        assertEquals(first, single.getNewValueName());
        assertEquals(catalog, term.getOldValueName());
    }

    @Test
    void translatesLegacyFlagsAndMasksBothRawAndDisplayedKeys() {
        var previous = LocaleContextHolder.getLocaleContext();
        try {
            var enable = diff("enable", "启用", "Disabled");
            var fallback = diff("fallback", true, "FALSE");
            var trigger = diff("triggerType", "cron", "event");
            var confirm = diff("confirmationLevel", "only-analysis", "unknown");
            var key = diff("apiKey", "test-secret-01", "test****02");
            var differences = List.of(enable, fallback, trigger, confirm, key);
            LocaleContextHolder.setLocale(Locale.SIMPLIFIED_CHINESE);
            logs.handleLogField(differences, DEFAULT_ORGANIZATION_ID);
            assertEquals("模型路由策略", Translator.get("log.modelStrategy"));
            assertEquals("模型降级设置（仅保留历史值）", fallback.getColumnName());
            assertEquals("是", fallback.getOldValueName());
            assertEquals("否", fallback.getNewValueName());
            assertEquals("定时触发", trigger.getOldValueName());
            assertEquals("仅分析并通知", confirm.getOldValueName());
            assertEquals("test****01", key.getOldValue());
            assertEquals("test****02", key.getNewValue());
            assertEquals(key.getOldValue(), key.getOldValueName());
            assertEquals(key.getNewValue(), key.getNewValueName());

            LocaleContextHolder.setLocale(Locale.US);
            logs.handleLogField(differences, DEFAULT_ORGANIZATION_ID);
            assertEquals("Model routing strategy", Translator.get("log.modelStrategy"));
            assertEquals("Model fallback setting (legacy value only)", fallback.getColumnName());
            assertEquals("Yes", fallback.getOldValueName());
            assertEquals("No", fallback.getNewValueName());
            assertEquals("Event", trigger.getNewValueName());
            assertEquals("Enabled", enable.getOldValueName());
            assertEquals("Disabled", enable.getNewValueName());
            assertEquals("unknown", confirm.getNewValueName());
            assertEquals("test****01", key.getOldValueName());
        } finally {
            LocaleContextHolder.setLocaleContext(previous);
        }
    }

    private String model(String org, String scope, String displayName) {
        String modelId = id();
        // 停用模型仍应显示在历史日志中，即使其密钥已不可解密。
        jdbc.update("""
                INSERT INTO agent_model
                (id, display_name, model_name, api_key, organization_id, create_time, update_time,
                 create_user, update_user, scope, user_id, enable)
                VALUES (?, ?, 'model-id', 'ENC:invalid', ?, 1, 1, 'admin', 'admin', ?, ?, false)
                """, modelId, displayName, org, scope, "USER".equals(scope) ? "admin" : null);
        return modelId;
    }

    private String catalog(String org) {
        String catalogId = id();
        jdbc.update("""
                INSERT INTO agent_term_catalog
                (id, name, organization_id, create_time, update_time, create_user, update_user)
                VALUES (?, 'Category', ?, 1, 1, 'admin', 'admin')
                """, catalogId, org);
        return catalogId;
    }

    private static JsonDifferenceDTO diff(String column, Object oldValue, Object newValue) {
        var difference = new JsonDifferenceDTO();
        difference.setColumn(column);
        difference.setOldValue(oldValue);
        difference.setNewValue(newValue);
        return difference;
    }

    private static String id() {
        return UUID.randomUUID().toString().replace("-", "");
    }
}
