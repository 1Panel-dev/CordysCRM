package cn.cordys.crm.opportunity.service;

import cn.cordys.common.constants.BusinessModuleField;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.service.BaseService;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.common.util.JSON;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.approval.constants.ApprovalFormTypeEnum;
import cn.cordys.crm.approval.service.ApprovalFlowService;
import cn.cordys.crm.approval.service.ApprovalResourceService;
import cn.cordys.crm.customer.mapper.ExtCustomerContactMapper;
import cn.cordys.crm.opportunity.domain.Opportunity;
import cn.cordys.crm.opportunity.dto.request.OpportunityApprovalSnapshotRequest;
import cn.cordys.crm.opportunity.dto.request.OpportunityBatchTransferRequest;
import cn.cordys.crm.opportunity.dto.request.OpportunityUpdateRequest;
import cn.cordys.crm.opportunity.dto.response.OpportunityStageResponse;
import cn.cordys.crm.opportunity.mapper.ExtOpportunityMapper;
import cn.cordys.crm.opportunity.mapper.ExtOpportunityStageConfigMapper;
import cn.cordys.crm.product.service.ProductService;
import cn.cordys.crm.system.constants.NotificationConstants;
import cn.cordys.crm.system.dto.response.BatchAffectReasonResponse;
import cn.cordys.crm.system.notice.CommonNoticeSendService;
import cn.cordys.crm.system.service.LogService;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.crm.system.service.ModuleFormService;
import cn.cordys.crm.system.service.StatisticFieldService;
import cn.cordys.mybatis.BaseMapper;
import org.apache.ibatis.session.ExecutorType;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyBoolean;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.same;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OpportunityTransferApprovalTest {

    private static final String USER_ID = "operator";
    private static final String ORG_ID = "test-org";
    private static final String NEW_OWNER = "new-owner";

    private final OpportunityService service = new OpportunityService();
    @SuppressWarnings("unchecked")
    private final BaseMapper<Opportunity> opportunityMapper = mock(BaseMapper.class);
    private final ExtOpportunityMapper extOpportunityMapper = mock(ExtOpportunityMapper.class);
    private final SqlSessionFactory sqlSessionFactory = mock(SqlSessionFactory.class);
    private final SqlSession sqlSession = mock(SqlSession.class);
    private final ExtCustomerContactMapper extCustomerContactMapper = mock(ExtCustomerContactMapper.class);
    private final LogService logService = mock(LogService.class);
    private final CommonNoticeSendService noticeSendService = mock(CommonNoticeSendService.class);
    private final ApprovalResourceService approvalResourceService = mock(ApprovalResourceService.class);
    private final ApprovalFlowService approvalFlowService = mock(ApprovalFlowService.class);
    private final OpportunityFieldService opportunityFieldService = mock(OpportunityFieldService.class);
    private final StatisticFieldService statisticFieldService = mock(StatisticFieldService.class);
    private final ProductService productService = mock(ProductService.class);
    private final ModuleFormCacheService moduleFormCacheService = mock(ModuleFormCacheService.class);
    private final BaseService baseService = mock(BaseService.class);
    private final OpportunityBatchTransferRequest request = new OpportunityBatchTransferRequest();
    private MockedStatic<Translator> translator;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        // 编辑回退内部会取翻译, 单测里没有 Spring 上下文, 直接回显 key
        translator = mockStatic(Translator.class, invocation -> invocation.getArgument(0));
        ReflectionTestUtils.setField(service, "opportunityMapper", opportunityMapper);
        ReflectionTestUtils.setField(service, "extOpportunityMapper", extOpportunityMapper);
        ReflectionTestUtils.setField(service, "sqlSessionFactory", sqlSessionFactory);
        ReflectionTestUtils.setField(service, "extCustomerContactMapper", extCustomerContactMapper);
        ReflectionTestUtils.setField(service, "logService", logService);
        ReflectionTestUtils.setField(service, "commonNoticeSendService", noticeSendService);
        ReflectionTestUtils.setField(service, "opportunityFieldService", opportunityFieldService);
        ReflectionTestUtils.setField(service, "statisticFieldService", statisticFieldService);
        ReflectionTestUtils.setField(service, "productService", productService);
        ReflectionTestUtils.setField(service, "moduleFormCacheService", moduleFormCacheService);
        ReflectionTestUtils.setField(service, "baseService", baseService);
        ReflectionTestUtils.setField(service, "approvalFlowService", approvalFlowService);
        // 状态权限默认放行全部, 让其余用例只关心转移本身; 收窄权限的用例自己再覆盖一次
        when(approvalFlowService.filterResourcesWithPermission(any(), any(), any(), any(), any(), any()))
                .thenAnswer(invocation -> permittedIds((List<Opportunity>) invocation.getArgument(1)));
        when(sqlSessionFactory.openSession(ExecutorType.BATCH)).thenReturn(sqlSession);
        when(sqlSession.getMapper(ExtOpportunityMapper.class)).thenReturn(extOpportunityMapper);
        request.setIds(List.of("opportunity-1", "opportunity-2"));
        request.setOwner(NEW_OWNER);
    }

    private static List<String> permittedIds(List<Opportunity> opportunities) {
        return opportunities.stream().map(Opportunity::getId).toList();
    }

    @AfterEach
    void tearDown() {
        translator.close();
    }

    @Test
    void onlyOpportunitiesWhoseOwnerChangesArePushedToApproval() {
        when(opportunityMapper.selectByIds(request.getIds()))
                .thenReturn(
                        List.of(opportunity("opportunity-1", "old-owner"), opportunity("opportunity-2", NEW_OWNER)));

        runTransfer();

        // 转移 SQL 逐条改写商机, 但负责人本就相同的商机不需要审批介入
        verify(approvalResourceService).batchTransferTriggerApproval(
                List.of("opportunity-1"), BusinessModuleField.OPPORTUNITY_OWNER, FormKey.OPPORTUNITY, ORG_ID, USER_ID,
                NEW_OWNER, null);
    }

    @Test
    void snapshotIsTakenBeforeTheTransferWrites() {
        when(opportunityMapper.selectByIds(request.getIds()))
                .thenReturn(List.of(opportunity("opportunity-1", "old-owner")));

        runTransfer();

        // 快照必须早于转移 SQL, 否则驳回/撤回会把负责人回退成转移后的值
        InOrder inOrder = inOrder(approvalResourceService, extOpportunityMapper);
        inOrder.verify(approvalResourceService).batchTransferTriggerApproval(
                List.of("opportunity-1"), BusinessModuleField.OPPORTUNITY_OWNER, FormKey.OPPORTUNITY, ORG_ID, USER_ID,
                NEW_OWNER, null);
        inOrder.verify(extOpportunityMapper).transfer(eq(NEW_OWNER), eq(USER_ID), eq("opportunity-1"), anyLong());
    }

    @Test
    void transferThatKeepsEveryOwnerStillGoesThroughTheEntryPointWithNoResource() {
        when(opportunityMapper.selectByIds(request.getIds()))
                .thenReturn(List.of(opportunity("opportunity-1", NEW_OWNER)));

        runTransfer();

        // 入口必须被调用, 由它自己短路; 若改成调用方提前 return, 这里的空集合断言会失败
        verify(approvalResourceService).batchTransferTriggerApproval(
                List.of(), BusinessModuleField.OPPORTUNITY_OWNER, FormKey.OPPORTUNITY, ORG_ID, USER_ID, NEW_OWNER,
                null);
    }

    @Test
    void onlyOpportunitiesWhoseOwnerChangesAreWrittenAndSynced() {
        when(opportunityMapper.selectByIds(request.getIds()))
                .thenReturn(
                        List.of(opportunity("opportunity-1", "old-owner"), opportunity("opportunity-2", NEW_OWNER)));

        runTransfer();

        // 转移 SQL 没有 owner != 的条件, 负责人本就相同的商机不该被无谓地改写 update_user/update_time
        verify(extOpportunityMapper).transfer(eq(NEW_OWNER), eq(USER_ID), eq("opportunity-1"), anyLong());
        verify(extOpportunityMapper, never()).transfer(anyString(), anyString(), eq("opportunity-2"), anyLong());
        // 联系人负责人同理: 只跟着真正换人的商机走
        verify(extCustomerContactMapper).updateContactById("contact-opportunity-1", NEW_OWNER);
        verify(extCustomerContactMapper, never()).updateContactById(eq("contact-opportunity-2"), anyString());
    }

    @Test
    void transferReportsChangedSkippedAndMissingCounts() {
        // 入参里带一个查不到的 id, 它既不算成功也不算跳过
        request.setIds(List.of("opportunity-1", "opportunity-2", "opportunity-3"));
        when(opportunityMapper.selectByIds(request.getIds()))
                .thenReturn(
                        List.of(opportunity("opportunity-1", "old-owner"), opportunity("opportunity-2", NEW_OWNER)));

        BatchAffectReasonResponse response = runTransfer();

        assertEquals(1, response.getSuccess());
        assertEquals(1, response.getSkip());
        assertEquals(1, response.getFail());
    }

    @Test
    void transferWithUnknownIdsOnlyReturnsNoResource() {
        when(opportunityMapper.selectByIds(request.getIds())).thenReturn(List.of());

        BatchAffectReasonResponse response = runTransfer();

        assertEquals(0, response.getSuccess());
        verify(extOpportunityMapper, never()).transfer(anyString(), anyString(), anyString(), anyLong());
    }

    @Test
    void statusPermissionIsCheckedBeforeTheApprovalIsRaised() {
        List<Opportunity> opportunities = List.of(opportunity("opportunity-1", "old-owner"),
                opportunity("opportunity-2", "old-owner"));
        when(opportunityMapper.selectByIds(request.getIds())).thenReturn(opportunities);

        runTransfer();

        // 与其他批量操作一致: 先按审批状态过滤出有权转移的商机, 再拿这批去提审
        InOrder inOrder = inOrder(approvalFlowService, approvalResourceService);
        inOrder.verify(approvalFlowService).filterResourcesWithPermission(
                eq(ApprovalFormTypeEnum.OPPORTUNITY.getValue()), same(opportunities),
                eq(PermissionConstants.OPPORTUNITY_MANAGEMENT_TRANSFER), eq(ORG_ID), any(), any());
        inOrder.verify(approvalResourceService).batchTransferTriggerApproval(
                List.of("opportunity-1", "opportunity-2"), BusinessModuleField.OPPORTUNITY_OWNER, FormKey.OPPORTUNITY,
                ORG_ID, USER_ID, NEW_OWNER, null);
    }

    @Test
    void transferLeavesOutTheOpportunitiesTheOperatorHasNoPermissionFor() {
        when(opportunityMapper.selectByIds(request.getIds()))
                .thenReturn(
                        List.of(opportunity("opportunity-1", "old-owner"), opportunity("opportunity-2", "old-owner")));
        // doReturn 而非 when: 默认 stub 已注册, when(...) 会先跑一遍它, 拿到的却是匹配器占位的 null
        doReturn(List.of("opportunity-1")).when(approvalFlowService)
                .filterResourcesWithPermission(any(), any(), any(), any(), any(), any());

        BatchAffectReasonResponse response = runTransfer();

        verify(approvalResourceService).batchTransferTriggerApproval(
                List.of("opportunity-1"), BusinessModuleField.OPPORTUNITY_OWNER, FormKey.OPPORTUNITY, ORG_ID, USER_ID,
                NEW_OWNER, null);
        verify(extOpportunityMapper).transfer(eq(NEW_OWNER), eq(USER_ID), eq("opportunity-1"), anyLong());
        verify(extOpportunityMapper, never()).transfer(anyString(), anyString(), eq("opportunity-2"), anyLong());
        verify(extCustomerContactMapper, never()).updateContactById(eq("contact-opportunity-2"), anyString());
        // 没权限的那些既不算成功也不算跳过, 与查不到的 id 一样落在 fail 里
        assertEquals(1, response.getSuccess());
        assertEquals(0, response.getSkip());
        assertEquals(1, response.getFail());
    }

    @Test
    void transferWithoutAnyPermittedOpportunityTouchesNothing() {
        when(opportunityMapper.selectByIds(request.getIds()))
                .thenReturn(
                        List.of(opportunity("opportunity-1", "old-owner"), opportunity("opportunity-2", "old-owner")));
        doReturn(List.of()).when(approvalFlowService)
                .filterResourcesWithPermission(any(), any(), any(), any(), any(), any());

        BatchAffectReasonResponse response = runTransfer();

        verify(approvalResourceService, never()).batchTransferTriggerApproval(any(), any(), any(), any(), any(), any(),
                any());
        verify(extOpportunityMapper, never()).transfer(anyString(), anyString(), anyString(), anyLong());
        assertEquals(0, response.getSuccess());
        assertEquals(2, response.getFail());
    }

    @Test
    void legacyEndStageSnapshotKeepsExistingCloseFields() {
        Opportunity row = opportunityInStage("lost", "won", "END");
        row.setActualEndTime(1706745600000L);
        row.setFailureReason("客户取消");
        String legacy = """
                {"id":"opportunity-1","owner":"operator","stage":"won"}
                """;

        revertSnapshot(row, legacy);

        verify(extOpportunityMapper).revertStageByApproval(eq(row.getId()), eq("won"), eq("lost"),
                eq(1706745600000L), eq("客户取消"), eq(USER_ID), anyLong());
    }

    @ParameterizedTest
    @CsvSource({
            "won, END, 1704067200000, , lost",
            "lost, END, 1704067200000, 原因一, won",
            "won, END, , , lost",
            "won, END, 1704067200000, , won",
            "open, AFOOT, , , won"
    })
    void revertingStageUsesTheOriginalCloseFieldsIncludingNulls(String originalStage, String type,
            Long originalTime, String originalReason, String submittedStage) {
        Opportunity row = opportunityInStage(originalStage, originalStage, type);
        row.setActualEndTime(originalTime);
        row.setFailureReason(originalReason);
        String snapshot = service.getPreUpdateSnapshotData(row.getId(), USER_ID, ORG_ID);
        // 模拟跨月流转后的持久化值，验证回退经过真实快照序列化、编辑、阶段回写的完整路径。
        row.setStage(submittedStage);
        row.setLastStage("earlier");
        row.setActualEndTime(1706745600000L);
        row.setFailureReason("lost".equals(submittedStage) ? "客户取消" : null);

        revertSnapshot(row, snapshot);

        String lastStage = originalStage.equals(submittedStage) ? "earlier" : submittedStage;
        verify(extOpportunityMapper).revertStageByApproval(eq(row.getId()), eq(originalStage), eq(lastStage),
                eq(originalTime), eq(originalReason), eq(USER_ID), anyLong());
    }

    private Opportunity opportunityInStage(String currentStage, String originalStage, String originalType) {
        var row = opportunity("opportunity-1", USER_ID);
        row.setStage(currentStage);
        row.setOrganizationId(ORG_ID);
        when(opportunityMapper.selectByPrimaryKey(row.getId())).thenReturn(row);
        var stages = mock(ExtOpportunityStageConfigMapper.class);
        var stage = new OpportunityStageResponse();
        stage.setId(originalStage);
        stage.setType(originalType);
        when(stages.getStageConfigList(ORG_ID)).thenReturn(List.of(stage));
        ReflectionTestUtils.setField(service, "extOpportunityStageConfigMapper", stages);
        ReflectionTestUtils.setField(service, "moduleFormService", mock(ModuleFormService.class));
        return row;
    }

    private void revertSnapshot(Opportunity row, String snapshot) {
        try (MockedStatic<CommonBeanFactory> beanFactory = mockStatic(CommonBeanFactory.class)) {
            beanFactory.when(() -> CommonBeanFactory.getBean(OpportunityService.class)).thenReturn(service);
            service.revertToSnapshot(row.getId(), USER_ID, ORG_ID, snapshot);
        }
    }

    @Test
    void revertPutsTheContactBackUnderTheRestoredOwner() {
        Opportunity row = opportunity("opportunity-1", NEW_OWNER);
        when(opportunityMapper.selectByPrimaryKey("opportunity-1")).thenReturn(row);
        // 让编辑回退的写回落回同一行上, 后续同步联系人时才能读到还原后的负责人
        doAnswer(invocation -> {
            Opportunity written = invocation.getArgument(0);
            row.setOwner(written.getOwner());
            row.setContactId(written.getContactId());
            return null;
        }).when(extOpportunityMapper).updateIncludeNullById(any(Opportunity.class));

        OpportunityApprovalSnapshotRequest snapshot = new OpportunityApprovalSnapshotRequest();
        snapshot.setId("opportunity-1");
        snapshot.setOwner("old-owner");
        snapshot.setContactId("contact-1");

        try (MockedStatic<CommonBeanFactory> beanFactory = mockStatic(CommonBeanFactory.class)) {
            beanFactory.when(() -> CommonBeanFactory.getBean(OpportunityService.class)).thenReturn(service);
            service.revertToSnapshot("opportunity-1", USER_ID, ORG_ID, JSON.toJSONString(snapshot));
        }

        // 转移会把联系人负责人一起改掉, 回退时必须跟着商机的负责人一起还原
        assertEquals("old-owner", row.getOwner());
        verify(extCustomerContactMapper).updateContactById("contact-1", "old-owner");
    }

    @Test
    void editWithOwnerChangeMovesTheContactAndNotifiesLikeATransfer() {
        Opportunity row = opportunity("opportunity-1", "old-owner");
        when(opportunityMapper.selectByPrimaryKey("opportunity-1")).thenReturn(row);

        service.update(editRequest(NEW_OWNER), USER_ID, ORG_ID);

        // 修改负责人时同步关联联系人，并触发转移通知。
        verify(extCustomerContactMapper).updateContactById("contact-1", NEW_OWNER);
        verify(noticeSendService).sendNoticeByConfig(anyString(), eq(NotificationConstants.Event.BUSINESS_TRANSFER),
                eq(USER_ID), eq(ORG_ID), eq(true), eq(true), same(row), isNull(), any(Opportunity.class), isNull());
    }

    @Test
    void editThatKeepsTheOwnerLeavesTheContactAndTheNoticeAlone() {
        Opportunity row = opportunity("opportunity-1", NEW_OWNER);
        when(opportunityMapper.selectByPrimaryKey("opportunity-1")).thenReturn(row);

        service.update(editRequest(NEW_OWNER), USER_ID, ORG_ID);

        // 只是改改金额之类的, 不该当成一次转移
        verify(extCustomerContactMapper, never()).updateContactById(anyString(), anyString());
        verify(noticeSendService, never()).sendNoticeByConfig(any(), eq(NotificationConstants.Event.BUSINESS_TRANSFER),
                any(), any(), anyBoolean(), anyBoolean(), any(), any(), any(), any());
    }

    private BatchAffectReasonResponse runTransfer() {
        try (MockedStatic<CommonBeanFactory> beanFactory = mockStatic(CommonBeanFactory.class)) {
            beanFactory.when(() -> CommonBeanFactory.getBean(ApprovalResourceService.class))
                    .thenReturn(approvalResourceService);
            return service.batchTransfer(request, USER_ID, ORG_ID);
        }
    }

    private OpportunityUpdateRequest editRequest(String owner) {
        OpportunityUpdateRequest update = new OpportunityUpdateRequest();
        update.setId("opportunity-1");
        update.setOwner(owner);
        update.setContactId("contact-1");
        return update;
    }

    private Opportunity opportunity(String id, String owner) {
        Opportunity opportunity = new Opportunity();
        opportunity.setId(id);
        opportunity.setName("opportunity-" + id);
        opportunity.setOwner(owner);
        opportunity.setContactId("contact-" + id);
        return opportunity;
    }
}
