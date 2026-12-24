package cn.cordys.crm.lead.service;

import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.dto.UserDeptDTO;
import cn.cordys.common.service.BaseService;
import cn.cordys.common.service.DataScopeService;
import cn.cordys.crm.approval.constants.ApprovalStatus;
import cn.cordys.crm.lead.domain.LeadPool;
import cn.cordys.crm.lead.domain.LeadPoolRecycleRule;
import cn.cordys.crm.lead.dto.response.LeadListResponse;
import cn.cordys.crm.search.response.advanced.AdvancedLeadPoolResponse;
import cn.cordys.crm.search.response.advanced.AdvancedLeadResponse;
import cn.cordys.crm.search.service.advanced.AdvancedLeadPoolSearchService;
import cn.cordys.crm.search.service.advanced.AdvancedLeadSearchService;
import cn.cordys.crm.system.constants.DictModule;
import cn.cordys.crm.system.constants.FieldType;
import cn.cordys.crm.system.domain.Dict;
import cn.cordys.crm.system.dto.DictConfigDTO;
import cn.cordys.crm.system.dto.field.PhoneField;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.service.DictService;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.crm.system.service.UserExtendService;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.util.ReflectionTestUtils.setField;

class LeadListServiceTest {

    private final LeadListService lists = new LeadListService();
    private final BaseService base = mock(BaseService.class);
    private final DataScopeService permissions = mock(DataScopeService.class);
    private final LeadPoolService pools = mock(LeadPoolService.class);
    @SuppressWarnings("unchecked")
    private final BaseMapper<LeadPoolRecycleRule> rules = mock(BaseMapper.class);
    private final LeadPool pool = new LeadPool();

    @BeforeEach
    void setUp() {
        LeadFieldService fields = mock(LeadFieldService.class);
        DictService dictionaries = mock(DictService.class);
        setField(lists, "leadFieldService", fields);
        setField(lists, "baseService", base);
        setField(lists, "leadPoolService", pools);
        setField(lists, "recycleRuleMapper", rules);
        setField(lists, "dictService", dictionaries);

        when(fields.getResourceFieldMap(List.of("lead"), true))
                .thenReturn(Map.of("lead", List.of(new BaseModuleFieldValue("mobile", "13800001234"))));
        when(base.getUserNameMap(List.of("owner", "follower", "creator")))
                .thenReturn(Map.of("owner", "负责人", "follower", "跟进人", "creator", "创建人"));
        when(base.getUserDeptMapByUserIds(List.of("owner"), "org"))
                .thenReturn(Map.of("owner", new UserDeptDTO("owner", "dept", "销售部")));
        Dict reason = new Dict();
        reason.setId("reason");
        reason.setName("回收原因");
        when(dictionaries.getDictConf(DictModule.CLUE_POOL_RS.name(), "org"))
                .thenReturn(DictConfigDTO.builder().dictList(List.of(reason)).build());
        pool.setId("pool");
        pool.setName("线索池");
        when(pools.getOwnersDefaultPoolMap(List.of("owner"), "org")).thenReturn(Map.of("owner", pool));
    }

    @Test
    void 普通列表无默认池时跳过规则查询并保留审批与原原因() {
        LeadService service = new LeadService();
        setField(service, "leadListService", lists);
        setField(service, "baseService", base);
        when(pools.getOwnersDefaultPoolMap(List.of("owner"), "org")).thenReturn(Map.of());
        when(pools.calcReservedDay(null, null, 20L, 10L)).thenReturn(null);
        when(base.getApprovingResourceFirstNodeApproved(List.of("lead"), "org")).thenReturn(Map.of("lead", true));
        when(base.getApprovingResourceSubmitterIds(List.of("lead"))).thenReturn(Map.of("lead", "submitter"));
        LeadListResponse row = lead(new LeadListResponse());
        row.setReasonId(" ");
        row.setApprovalStatus(ApprovalStatus.APPROVING.name());

        assertSame(row, service.buildListData(List.of(row), "org").getFirst());
        verifyNoInteractions(rules);
        assertNull(row.getRecyclePoolName());
        assertNull(row.getReservedDays());
        assertEquals("原原因", row.getReasonName());
        assertEquals("销售部", row.getDepartmentName());
        assertEquals("负责人", row.getOwnerName());
        assertEquals("跟进人", row.getFollowerName());
        assertEquals("创建人", row.getCreateUserName());
        assertEquals("负责人", row.getUpdateUserName());
        assertTrue(row.getFirstApproved());
        assertEquals("submitter", row.getSubmitterId());
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void 高级搜索在副本中按权限清理敏感字段(boolean allowed) {
        AdvancedLeadSearchService service = new AdvancedLeadSearchService();
        setField(service, "leadListService", lists);
        setField(service, "dataScopeService", permissions);
        when(permissions.hasDataPermission("user", "org", "owner", PermissionConstants.LEAD_MANAGEMENT_READ))
                .thenReturn(allowed);
        LeadPoolRecycleRule rule = new LeadPoolRecycleRule();
        rule.setPoolId("pool");
        when(rules.selectListByLambda(any())).thenReturn(List.of(rule));
        when(pools.calcReservedDay(pool, rule, 20L, 10L)).thenReturn(3);
        LeadListResponse source = lead(new LeadListResponse());
        source.setReasonId(" ");

        AdvancedLeadResponse row = service.buildLeadList(List.of(source), "org", "user").getFirst();
        assertEquals(allowed, row.isHasPermission());
        assertEquals(3, row.getReservedDays());
        assertNull(row.getReasonName());
        assertEquals(allowed ? "线索池" : null, row.getRecyclePoolName());
        assertEquals(allowed ? "联系人" : null, row.getContact());
        assertEquals(allowed ? "13900001234" : null, row.getPhone());
        assertEquals(allowed ? 1 : 0, row.getModuleFields().size());
        assertEquals(1, source.getModuleFields().size());
        assertEquals("13900001234", source.getPhone());
    }

    @ParameterizedTest
    @CsvSource({ "false,true,false", "true,false,false", "true,true,true" })
    @SuppressWarnings("unchecked")
    void 线索池搜索要求池可见且具备数据权限并对电话脱敏(boolean visible, boolean permitted, boolean allowed) {
        AdvancedLeadPoolSearchService service = new AdvancedLeadPoolSearchService();
        BaseMapper<LeadPool> poolMapper = mock(BaseMapper.class);
        UserExtendService users = mock(UserExtendService.class);
        ModuleFormCacheService forms = mock(ModuleFormCacheService.class);
        setField(service, "leadListService", lists);
        setField(service, "leadPoolMapper", poolMapper);
        setField(service, "userExtendService", users);
        setField(service, "dataScopeService", permissions);
        setField(service, "moduleFormCacheService", forms);
        pool.setScopeId("[\"team\"]");
        pool.setOwnerId("[]");
        when(poolMapper.selectListByLambda(any())).thenReturn(List.of(pool));
        when(users.getScopeOwnerIds(List.of("team"), "org")).thenReturn(visible ? List.of("user") : List.of());
        when(permissions.hasDataPermission("user", "org", List.of(), PermissionConstants.LEAD_MANAGEMENT_POOL_READ))
                .thenReturn(permitted);
        PhoneField phone = new PhoneField();
        phone.setType(FieldType.PHONE.name());
        phone.setId("mobile");
        ModuleFormConfigDTO form = new ModuleFormConfigDTO();
        form.setFields(List.of(phone));
        when(forms.getBusinessFormConfig(FormKey.CLUE.getKey(), "org")).thenReturn(form);
        AdvancedLeadPoolResponse row = lead(new AdvancedLeadPoolResponse());

        assertSame(row, service.buildListData(List.of(row), "org", "user").getFirst());
        assertEquals(allowed, row.isHasPermission());
        assertEquals("销售部", row.getDepartmentName());
        assertEquals(allowed ? "线索池" : null, row.getRecyclePoolName());
        assertEquals(allowed ? "回收原因" : null, row.getReasonName());
        assertEquals(allowed ? "联系人" : null, row.getContact());
        assertEquals(allowed ? "13900******" : null, row.getPhone());
        if (allowed) {
            assertEquals("13800******", row.getModuleFields().getFirst().getFieldValue());
        } else {
            assertTrue(row.getModuleFields().isEmpty());
        }
    }

    private <T extends LeadListResponse> T lead(T lead) {
        lead.setId("lead");
        lead.setOwner("owner");
        lead.setFollower("follower");
        lead.setCreateUser("creator");
        lead.setUpdateUser("owner");
        lead.setCreateTime(10L);
        lead.setCollectionTime(20L);
        lead.setPoolId("pool");
        lead.setReasonId("reason");
        lead.setReasonName("原原因");
        lead.setContact("联系人");
        lead.setPhone("13900001234");
        return lead;
    }
}
