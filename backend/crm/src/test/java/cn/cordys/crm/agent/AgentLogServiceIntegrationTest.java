package cn.cordys.crm.agent;

import cn.cordys.common.dto.JsonDifferenceDTO;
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

@Transactional
class AgentLogServiceIntegrationTest extends BaseTest {

    @Resource
    private AgentLogService logs;
    @Resource
    private JdbcTemplate jdbc;

    @Test
    void resolvesOnlyCurrentOrganizationCatalogNames() {
        String org = id();
        String catalog = catalog(org);
        String otherCatalog = catalog(id());
        var term = diff("catalogId", catalog, otherCatalog);

        logs.handleLogField(List.of(term), org);
        assertEquals("Category", term.getOldValueName());
        assertEquals(otherCatalog, term.getNewValueName());

        logs.handleLogField(List.of(term), " ");
        assertEquals(catalog, term.getOldValueName());
    }

    @Test
    void translatesLegacyFlagsAndMasksBothRawAndDisplayedKeys() {
        var previous = LocaleContextHolder.getLocaleContext();
        try {
            var enable = diff("enable", "启用", "Disabled");
            var scope = diff("scope", "SYSTEM", "USER");
            var key = diff("apiKey", "test-secret-01", "test****02");
            var differences = List.of(enable, scope, key);
            LocaleContextHolder.setLocale(Locale.SIMPLIFIED_CHINESE);
            logs.handleLogField(differences, DEFAULT_ORGANIZATION_ID);
            assertEquals("系统模型", scope.getOldValueName());
            assertEquals("个人模型", scope.getNewValueName());
            assertEquals("test****01", key.getOldValue());
            assertEquals("test****02", key.getNewValue());
            assertEquals(key.getOldValue(), key.getOldValueName());
            assertEquals(key.getNewValue(), key.getNewValueName());

            LocaleContextHolder.setLocale(Locale.US);
            logs.handleLogField(differences, DEFAULT_ORGANIZATION_ID);
            assertEquals("System model", scope.getOldValueName());
            assertEquals("Personal model", scope.getNewValueName());
            assertEquals("Enabled", enable.getOldValueName());
            assertEquals("Disabled", enable.getNewValueName());
            assertEquals("test****01", key.getOldValueName());
        } finally {
            LocaleContextHolder.setLocaleContext(previous);
        }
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
