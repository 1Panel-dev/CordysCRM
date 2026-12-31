package cn.cordys.crm.lead.service;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.mapper.CommonMapper;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.lead.domain.Lead;
import cn.cordys.crm.lead.domain.LeadPool;
import cn.cordys.crm.lead.mapper.ExtLeadMapper;
import cn.cordys.crm.system.service.UserExtendService;
import cn.cordys.mybatis.BaseMapper;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class PoolLeadExportSelectionTest {
    private final PoolLeadService service = new PoolLeadService();
    @SuppressWarnings("unchecked")
    private final BaseMapper<LeadPool> pools = mock(BaseMapper.class);
    @SuppressWarnings("unchecked")
    private final BaseMapper<Lead> leads = mock(BaseMapper.class);
    private final UserExtendService members = mock(UserExtendService.class);
    private final List<String> ids = List.of("first", "second");
    private final Lead first = lead("first", "pool1");
    private final Lead second = lead("second", "pool2");

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "poolMapper", pools);
        ReflectionTestUtils.setField(service, "leadMapper", leads);
        ReflectionTestUtils.setField(service, "userExtendService", members);
        when(leads.selectByIds(ids)).thenReturn(List.of(first, second));
        when(pools.selectByPrimaryKey("pool1")).thenReturn(pool("pool1", "org"));
        when(pools.selectByPrimaryKey("pool2")).thenReturn(pool("pool2", "org"));
        when(members.getScopeOwnerIds(List.of("pool1"), "org")).thenReturn(List.of("member"));
    }

    @Test
    void allSelectedPoolsRequireMembership() {
        try (MockedStatic<Translator> ignored = mockStatic(Translator.class)) {
            assertThrows(GenericException.class, () -> service.checkExportSelection(ids, "member", "org"));
            when(members.getScopeOwnerIds(List.of("pool2"), "org")).thenReturn(List.of("member"));
            assertArrayEquals(new String[] { "pool1", "pool2" }, service.checkExportSelection(ids, "member", "org"));
            when(pools.selectByPrimaryKey("pool2")).thenReturn(pool("pool2", "foreign"));
            assertThrows(GenericException.class, () -> service.checkExportSelection(ids, "admin", "org"));
        }
    }

    @Test
    void missingClaimedAndForeignRowsCannotBeSelected() {
        try (MockedStatic<Translator> ignored = mockStatic(Translator.class)) {
            second.setInSharedPool(false);
            assertThrows(GenericException.class, () -> service.checkExportSelection(ids, "admin", "org"));
            second.setInSharedPool(true);
            second.setOrganizationId("foreign");
            assertThrows(GenericException.class, () -> service.checkExportSelection(ids, "admin", "org"));
            when(leads.selectByIds(ids)).thenReturn(List.of(first));
            assertThrows(GenericException.class, () -> service.checkExportSelection(ids, "admin", "org"));
        }
    }

    @Test
    void exportQueryEnforcesAuthorizedPoolsAndSeparatesPrivateLeads() {
        Configuration config = new Configuration();
        config.addMapper(CommonMapper.class);
        config.addMapper(ExtLeadMapper.class);
        var statement = config.getMappedStatement(ExtLeadMapper.class.getName() + ".getListByIds");
        String sql = statement.getBoundSql(Map.of("ids", ids, "orgId", "org", "pool", true,
                "poolIds", new String[] { "pool1", "pool2" })).getSql().replaceAll("\\s+", "");
        assertTrue(sql.contains("c.organization_id=?andc.idin(?,?)"));
        assertTrue(sql.contains("c.in_shared_poolistrueandc.pool_idin(?,?)"));
        assertTrue(statement.getBoundSql(Map.of("ids", ids, "orgId", "org", "pool", true))
                .getSql().contains("and 0 = 1"));
        assertTrue(statement.getBoundSql(Map.of("ids", ids, "orgId", "org", "pool", false))
                .getSql().contains("c.in_shared_pool is false"));
    }

    private Lead lead(String id, String poolId) {
        Lead lead = new Lead();
        lead.setId(id);
        lead.setPoolId(poolId);
        lead.setInSharedPool(true);
        lead.setOrganizationId("org");
        return lead;
    }

    private LeadPool pool(String id, String orgId) {
        LeadPool pool = new LeadPool();
        pool.setId(id);
        pool.setScopeId("[\"" + id + "\"]");
        pool.setOwnerId("[]");
        pool.setOrganizationId(orgId);
        return pool;
    }
}
