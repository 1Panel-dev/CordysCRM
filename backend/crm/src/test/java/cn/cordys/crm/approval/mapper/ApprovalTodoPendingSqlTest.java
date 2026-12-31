package cn.cordys.crm.approval.mapper;

import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.ParameterMapping;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 校验待办列表和统计排除已撤销实例，并保留任务、节点及类型过滤。
 */
class ApprovalTodoPendingSqlTest {

    private static Configuration configuration;

    @BeforeAll
    static void loadMapperXml() throws Exception {
        configuration = new Configuration();
        String resource = ExtApprovalTaskMapper.class.getName().replace('.', '/') + ".xml";
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(resource)) {
            assertNotNull(in, "找不到 Mapper XML：" + resource);
            new XMLMapperBuilder(in, configuration, resource, configuration.getSqlFragments()).parse();
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = { "contract", "custom-form-a" })
    void pendingListExcludesRevokedInstancesForEveryResourceType(String resourceType) {
        Map<String, Object> parameters = new HashMap<>(Map.of(
                "approverId", "approver-a", "organizationId", "org-a", "pendingStatus", "APPROVING", "resourceName", ""));
        parameters.put("resourceType", resourceType);
        BoundSql sql = configuration.getMappedStatement(ExtApprovalTaskMapper.class.getName() + ".selectPendingTasks")
                .getBoundSql(parameters);

        assertPendingScope(sql);
        boolean filtered = resourceType != null && !resourceType.isEmpty();
        assertEquals(filtered, sql.getSql().contains("AND ai.type = ?"));
        assertEquals(filtered ? List.of("approverId", "organizationId", "pendingStatus", "resourceType")
                        : List.of("approverId", "organizationId", "pendingStatus"),
                sql.getParameterMappings().stream().map(ParameterMapping::getProperty).toList());
        assertEquals(filtered ? List.of("approver-a", "org-a", "APPROVING", resourceType)
                        : List.of("approver-a", "org-a", "APPROVING"),
                sql.getParameterMappings().stream().map(mapping -> parameters.get(mapping.getProperty())).toList());
    }

    @ParameterizedTest
    @ValueSource(strings = { "selectPendingTasks", "selectProcessedTasks", "selectInitiatedTasks", "selectCcTasks" })
    void ordinaryListsRequireCurrentUserAndOrganizationBeforePaging(String query) {
        boolean initiated = query.equals("selectInitiatedTasks");
        String userKey = initiated ? "submitterId" : "approverId";
        String userColumn = initiated ? "ai.submitter_id" : "at.approver_id";
        var parameters = Map.of(userKey, "user-a", "organizationId", "org-a", "pendingStatus", "APPROVING");
        BoundSql sql = configuration.getMappedStatement(ExtApprovalTaskMapper.class.getName() + "." + query)
                .getBoundSql(parameters);
        String text = sql.getSql().replaceAll("\\s+", " ");
        assertTrue(text.contains("INNER JOIN approval_flow_version afv ON afv.id = ai.flow_version_id"));
        assertTrue(text.contains("WHERE " + userColumn + " = ? AND afv.organization_id = ?"));
        assertEquals(List.of(userKey, "organizationId"), sql.getParameterMappings().stream()
                .limit(2).map(ParameterMapping::getProperty).toList());
        assertFalse(text.contains("DISTINCT"));
    }

    @Test
    void exactLookupBindsTaskIdsWithinCurrentUserAndOrganizationForBothLists() {
        var parameters = Map.of("approverId", "approver-a", "pendingStatus", "APPROVING",
                "organizationId", "org-a", "taskIds", List.of("task-a", "task-b"));
        for (String query : List.of("selectPendingTasks", "selectProcessedTasks")) {
            BoundSql sql = configuration.getMappedStatement(ExtApprovalTaskMapper.class.getName() + "." + query)
                    .getBoundSql(parameters);
            String text = sql.getSql().replaceAll("\\s+", " ");
            assertTrue(text.contains("at.approver_id = ? AND afv.organization_id = ? AND at.id IN ( ? , ? )"));
            assertTrue(text.contains("at.status AS approvalTaskStatus"));
            assertTrue(text.contains("ai.approval_status AS dataResult"));
            assertTrue(text.contains("approver.name AS approvalName"));
            assertTrue(text.contains("approver.id = at.approver_id"));
            assertTrue(text.contains("an.name AS approvalNodeName"));
            assertTrue(text.contains("an.id = at.node_id AND an.flow_version_id = ai.flow_version_id"));
            if ("selectPendingTasks".equals(query)) {
                assertPendingScope(sql);
            } else {
                assertTrue(text.contains("at.status NOT IN ('APPROVING','NONE','REVOKED')"));
                assertTrue(text.contains("at.action IS NOT NULL"));
            }
        }
    }

    @Test
    void pendingCountExcludesRevokedInstancesAndOtherOrganizationsAcrossAllResourceTypes() {
        Map<String, Object> parameters = Map.of("approverId", "approver-a", "pendingStatus", "APPROVING",
                "organizationId", "org-a");
        BoundSql sql = configuration.getMappedStatement(ExtApprovalTaskMapper.class.getName() + ".countPendingGroupByType")
                .getBoundSql(parameters);

        assertPendingScope(sql);
        String text = sql.getSql().replaceAll("\\s+", " ");
        assertTrue(text.contains("SELECT DISTINCT at.instance_id"));
        assertTrue(text.contains("INNER JOIN approval_flow_version afv ON afv.id = ai.flow_version_id"));
        assertTrue(text.contains("WHERE at.approver_id = ? AND afv.organization_id = ? AND at.status = ?"));
        assertTrue(sql.getSql().contains("GROUP BY ai.type"));
        assertFalse(sql.getSql().contains("AND ai.type = ?"));
        assertEquals(List.of("approverId", "organizationId", "pendingStatus"),
                sql.getParameterMappings().stream().map(ParameterMapping::getProperty).toList());
        assertEquals(List.of("approver-a", "org-a", "APPROVING"),
                sql.getParameterMappings().stream().map(mapping -> parameters.get(mapping.getProperty())).toList());
    }

    private void assertPendingScope(BoundSql boundSql) {
        String sql = boundSql.getSql().replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
        assertTrue(sql.contains("AI.APPROVAL_STATUSNOTIN('APPROVED','UNAPPROVED','REVOKED')"),
                "待办列表和统计均应排除已通过、已驳回和已撤销实例");
        assertTrue(sql.contains("AT.APPROVER_ID=?"));
        assertTrue(sql.contains("AT.STATUS=?"));
        assertTrue(sql.contains("AI.CURRENT_NODE_ID=AT.NODE_ID"));
    }
}
