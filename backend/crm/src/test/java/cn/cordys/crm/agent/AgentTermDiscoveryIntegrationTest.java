package cn.cordys.crm.agent;

import cn.cordys.common.exception.GenericException;
import cn.cordys.crm.agent.dto.AgentTermDiscoveryAdoptRequest;
import cn.cordys.crm.agent.dto.AgentTermDiscoveryBatchSaveRequest;
import cn.cordys.crm.agent.dto.AgentTermDiscoveryQueryRequest;
import cn.cordys.crm.agent.dto.AgentTermDiscoveryResponse;
import cn.cordys.crm.agent.service.AgentTermDiscoveryService;
import cn.cordys.crm.base.BaseTest;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

class AgentTermDiscoveryIntegrationTest extends BaseTest {

    private static final String MIGRATION = "migration/1.10.3/ddl/V1.10.3_3__agent_term_discovery_scope.sql";
    private static final String API = "/agent-term-discovery";

    @Resource
    private JdbcTemplate jdbc;
    @Resource
    private AgentTermDiscoveryService discoveries;

    @Test
    void sameTermIsIndependentAcrossOrganizationsAndUnassignedRowsStayHidden() throws Exception {
        String term = "test-" + UUID.randomUUID();
        String otherOrg = id();
        String orphanId = id();
        String catalogId = id();
        var query = new AgentTermDiscoveryQueryRequest();
        query.setCurrent(1);
        query.setPageSize(10);
        query.setKeyword(term);
        try {
            jdbc.update("""
                    INSERT INTO agent_term_discovery (id, free_term, reference, create_time, organization_id)
                    VALUES (?, ?, 'unassigned', 1, '')
                    """, orphanId, term);
            jdbc.update("""
                    INSERT INTO agent_term_catalog
                    (id, name, organization_id, create_user, update_user, create_time, update_time)
                    VALUES (?, ?, ?, 'admin', 'admin', 1, 1)
                    """, catalogId, term, DEFAULT_ORGANIZATION_ID);

            assertThrows(GenericException.class, () -> discoveries.batchSave(batch(term, "unknown"), " "));
            assertEquals(1, discoveries.batchSave(batch(term, "other"), otherOrg));
            assertEquals(0, discoveries.batchSave(batch(term, "duplicate"), otherOrg));
            requestPostWithOk(API + "/batch-save", batch(term, "current")).andExpect(jsonPath("$.data.count").value(1));
            requestPostWithOk(API + "/batch-save", batch(term, "duplicate")).andExpect(jsonPath("$.data.count").value(0));

            var page = getPageResult(requestPostWithOkAndReturn(API + "/page", query), AgentTermDiscoveryResponse.class);
            assertEquals(1, page.getTotal());
            assertEquals("current", page.getList().getFirst().getReference());
            var other = discoveries.page(query, otherOrg);
            assertEquals(1, other.getTotal());
            assertEquals("other", other.getList().getFirst().getReference());
            var otherId = other.getList().getFirst().getId();

            var adopt = new AgentTermDiscoveryAdoptRequest();
            adopt.setCatalogId(catalogId);
            adopt.setEnable(true);
            for (String id : List.of(orphanId, otherId)) {
                adopt.setId(id);
                assertThrows(GenericException.class, () -> discoveries.adopt(adopt, "admin", DEFAULT_ORGANIZATION_ID));
                assertThrows(GenericException.class, () -> discoveries.ignore(id, DEFAULT_ORGANIZATION_ID));
            }
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM agent_term WHERE catalog_id = ?", Integer.class, catalogId));

            adopt.setId(page.getList().getFirst().getId());
            requestPostWithOk(API + "/adopt", adopt);
            assertEquals(DEFAULT_ORGANIZATION_ID, jdbc.queryForObject(
                    "SELECT organization_id FROM agent_term WHERE catalog_id = ? AND standard_term = ?",
                    String.class, catalogId, term));
            assertTrue(discoveries.page(query, DEFAULT_ORGANIZATION_ID).getList().isEmpty());
            assertThrows(GenericException.class, () -> discoveries.adopt(adopt, "admin", DEFAULT_ORGANIZATION_ID));
            String edited = term + "-edited";
            assertEquals(1, discoveries.batchSave(batch(term, "current"), DEFAULT_ORGANIZATION_ID));
            adopt.setId(discoveries.page(query, DEFAULT_ORGANIZATION_ID).getList().getFirst().getId());
            adopt.setStandardTerm(edited);
            requestPostWithOk(API + "/adopt", adopt);
            assertEquals(1, jdbc.queryForObject(
                    "SELECT COUNT(*) FROM agent_term WHERE catalog_id = ? AND standard_term = ?",
                    Integer.class, catalogId, edited));
            assertEquals(1, discoveries.page(query, otherOrg).getTotal());
            discoveries.ignore(otherId, otherOrg);
            assertTrue(discoveries.page(query, otherOrg).getList().isEmpty());
            assertEquals(orphanId, jdbc.queryForObject(
                    "SELECT id FROM agent_term_discovery WHERE free_term = ?", String.class, term));
        } finally {
            jdbc.update("DELETE FROM agent_term WHERE catalog_id = ?", catalogId);
            jdbc.update("DELETE FROM agent_term_catalog WHERE id = ?", catalogId);
            jdbc.update("DELETE FROM agent_term_discovery WHERE free_term = ?", term);
        }
    }

    /** 临时表不出现在 information_schema 中，使用独立随机表名验证迁移和重复执行。 */
    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    void migrationOnlyAssignsLegacyRecordsToASoleOrganization(int organizations) throws IOException {
        String prefix = "td_" + id() + "_";
        String table = prefix + "discovery";
        String orgTable = prefix + "org";
        String sql = new ClassPathResource(MIGRATION).getContentAsString(StandardCharsets.UTF_8)
                .replace("agent_term_discovery", table)
                .replace("sys_organization", orgTable);
        try {
            jdbc.execute("CREATE TABLE " + orgTable + " (id VARCHAR(32) PRIMARY KEY)");
            jdbc.execute("""
                    CREATE TABLE %s (
                        id VARCHAR(32) PRIMARY KEY, free_term VARCHAR(255) NOT NULL, create_time BIGINT NOT NULL
                    ) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4
                    """.formatted(table));
            for (int i = 1; i <= organizations; i++) {
                jdbc.update("INSERT INTO " + orgTable + " VALUES (?)", "org-" + i);
            }
            jdbc.update("INSERT INTO " + table + " VALUES ('1', 'same', 0), ('2', 'same', 1)");
            migrate(sql);
            var owners = jdbc.queryForList("SELECT organization_id FROM " + table, String.class);
            assertEquals(2, owners.size());
            for (String owner : owners) {
                assertEquals(organizations == 1 ? "org-1" : null, owner);
            }

            jdbc.update("UPDATE " + table + " SET organization_id = 'existing' WHERE id = '1'");
            migrate(sql);
            assertEquals("existing", jdbc.queryForObject(
                    "SELECT organization_id FROM " + table + " WHERE id = '1'", String.class));
        } finally {
            jdbc.execute("DROP TABLE IF EXISTS " + table + ", " + orgTable);
        }
    }

    private void migrate(String sql) {
        jdbc.execute((ConnectionCallback<Void>) connection -> {
            ScriptUtils.executeSqlScript(connection, new ByteArrayResource(sql.getBytes(StandardCharsets.UTF_8)));
            return null;
        });
    }

    private static AgentTermDiscoveryBatchSaveRequest batch(String term, String reference) {
        var item = new AgentTermDiscoveryBatchSaveRequest.DiscoveryItem();
        item.setFreeTerm(term);
        item.setReference(reference);
        var request = new AgentTermDiscoveryBatchSaveRequest();
        request.setDiscoveries(List.of(item, item));
        return request;
    }

    private static String id() {
        return UUID.randomUUID().toString().replace("-", "");
    }
}
