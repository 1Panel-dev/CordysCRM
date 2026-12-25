package cn.cordys.crm.lead.service;

import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.approval.constants.ApprovalFormTypeEnum;
import cn.cordys.crm.approval.constants.ApprovalStatus;
import cn.cordys.crm.approval.service.ApprovalFlowService;
import cn.cordys.crm.lead.domain.Lead;
import cn.cordys.crm.lead.domain.LeadPool;
import cn.cordys.crm.lead.mapper.ExtLeadMapper;
import cn.cordys.crm.system.dto.request.BatchPoolReasonRequest;
import cn.cordys.crm.system.dto.request.PoolReasonRequest;
import cn.cordys.crm.system.dto.response.BatchAffectResponse;
import cn.cordys.crm.system.notice.CommonNoticeSendService;
import cn.cordys.crm.system.service.LogService;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InOrder;
import org.mockito.MockMakers;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyBoolean;
import static org.mockito.Mockito.anyList;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.argThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.same;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

class LeadBatchToPoolApprovalTest {

    private static final String USER_ID = "operator";
    private static final String ORG_ID = "test-org";
    private static final String OWNER = "owner-1";

    private final LeadService service = new LeadService();
    @SuppressWarnings("unchecked")
    private final BaseMapper<Lead> leadMapper = mock(BaseMapper.class);
    private final ApprovalFlowService approvalFlowService = mock(ApprovalFlowService.class);
    private final LeadPoolService leadPoolService = mock(LeadPoolService.class);
    private final LeadOwnerHistoryService ownerHistoryService = mock(LeadOwnerHistoryService.class);
    private final ExtLeadMapper extLeadMapper = mock(ExtLeadMapper.class);
    private final LogService logService = mock(LogService.class);
    private final CommonNoticeSendService noticeSendService = mock(CommonNoticeSendService.class);
    private final BatchPoolReasonRequest request = new BatchPoolReasonRequest();
    private MockedStatic<Translator> translator;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        // 回收日志与错误提示要取翻译, 单测里没有 Spring 上下文, 直接回显 key
        translator = mockStatic(Translator.class, withSettings().mockMaker(MockMakers.INLINE)
                .defaultAnswer(invocation -> invocation.getArgument(0)));
        ReflectionTestUtils.setField(service, "leadMapper", leadMapper);
        ReflectionTestUtils.setField(service, "approvalFlowService", approvalFlowService);
        ReflectionTestUtils.setField(service, "leadPoolService", leadPoolService);
        ReflectionTestUtils.setField(service, "leadOwnerHistoryService", ownerHistoryService);
        ReflectionTestUtils.setField(service, "extLeadMapper", extLeadMapper);
        ReflectionTestUtils.setField(service, "logService", logService);
        ReflectionTestUtils.setField(service, "commonNoticeSendService", noticeSendService);
        // 状态权限默认放行全部, 让其余用例只关心回收本身; 收窄权限的用例自己再覆盖一次
        when(approvalFlowService.filterResourcesWithPermission(any(), any(), any(), any(), any(), any()))
                .thenAnswer(invocation -> permittedIds((List<Lead>) invocation.getArgument(1)));
        when(leadMapper.selectListByLambda(any())).thenReturn(List.of());
        // 未指定目标线索池时按负责人的默认线索池回收
        when(leadPoolService.getOwnersDefaultPoolMap(any(), any()))
                .thenReturn(Map.of(OWNER, pool("pool-1", "默认线索池")));

        request.setIds(List.of("clue-1", "clue-2"));
        request.setReasonId("reason-1");
    }

    private static List<String> permittedIds(List<Lead> leads) {
        return leads.stream().map(Lead::getId).toList();
    }

    @AfterEach
    void tearDown() {
        translator.close();
    }

    @Test
    void statusPermissionIsCheckedBeforeTheRecycleWrites() {
        List<Lead> leads = List.of(lead("clue-1"), lead("clue-2"));
        when(leadMapper.selectListByLambda(any())).thenReturn(leads);

        service.batchToPool(request, USER_ID, ORG_ID);

        // 与其他批量操作一致: 先按审批状态过滤出有权回收的线索, 再去写回收 SQL
        InOrder inOrder = inOrder(approvalFlowService, extLeadMapper);
        inOrder.verify(approvalFlowService).filterResourcesWithPermission(
                eq(ApprovalFormTypeEnum.CLUE.getValue()), same(leads),
                eq(PermissionConstants.LEAD_MANAGEMENT_RECYCLE), eq(ORG_ID), any(), any());
        inOrder.verify(extLeadMapper, times(2)).moveToPool(any(Lead.class));
    }

    @Test
    void leadsTheOperatorHasNoPermissionForAreNotMoved() {
        when(leadMapper.selectListByLambda(any())).thenReturn(List.of(lead("clue-1"), lead("clue-2")));
        // doReturn 而非 when: 默认 stub 已注册, when(...) 会先跑一遍它, 拿到的却是匹配器占位的 null
        doReturn(List.of("clue-1")).when(approvalFlowService)
                .filterResourcesWithPermission(any(), any(), any(), any(), any(), any());

        BatchAffectResponse response = service.batchToPool(request, USER_ID, ORG_ID);

        // 无权回收的线索不能跟着一起被移入线索池, 负责人也不该被清空
        verify(extLeadMapper).moveToPool(argThat(lead -> "clue-1".equals(lead.getId())));
        verify(extLeadMapper, never()).moveToPool(argThat(lead -> "clue-2".equals(lead.getId())));
        verify(noticeSendService, never()).sendNotice(any(), any(), eq("clue-clue-2"), anyString(), anyString(),
                anyList(), anyBoolean());
        // 没权限的那些既不算成功也不跳过, 与查不到的 id 一样落在 fail 里
        assertEquals(1, response.getSuccess());
        assertEquals(1, response.getFail());
    }

    @ParameterizedTest
    @EnumSource(value = ApprovalStatus.class, names = { "PENDING", "APPROVING", "APPROVED", "UNAPPROVED", "REVOKED" })
    void recycleWithoutAnyPermittedLeadIsRejectedBeforeWrites(ApprovalStatus status) {
        Lead lead = lead("clue-1");
        lead.setApprovalStatus(status.name());
        when(leadMapper.selectListByLambda(any())).thenReturn(List.of(lead));
        doReturn(List.of()).when(approvalFlowService)
                .filterResourcesWithPermission(any(), any(), any(), any(), any(), any());

        GenericException exception = assertThrows(GenericException.class,
                () -> service.batchToPool(request, USER_ID, ORG_ID));

        assertEquals("clue.to.pool.approval.permission.denied", exception.getMessage());
        assertEquals("OPERATION_FORBIDDEN", exception.getReasonCode());
        verifyNoInteractions(leadPoolService, extLeadMapper, ownerHistoryService, logService, noticeSendService);
    }

    @Test
    void singleLeadServiceUsesTheSameApprovalPermissionCheck() {
        when(leadMapper.selectListByLambda(any())).thenReturn(List.of(lead("clue-1")));
        doReturn(List.of()).when(approvalFlowService)
                .filterResourcesWithPermission(any(), any(), any(), any(), any(), any());
        PoolReasonRequest singleRequest = new PoolReasonRequest();
        singleRequest.setId("clue-1");

        GenericException exception = assertThrows(GenericException.class,
                () -> service.toPool(singleRequest, USER_ID, ORG_ID));

        assertEquals("clue.to.pool.approval.permission.denied", exception.getMessage());
        verifyNoInteractions(leadPoolService, extLeadMapper, ownerHistoryService, logService, noticeSendService);
    }

    @Test
    void missingLeadsAreNotReportedAsApprovalPermissionDenied() {
        BatchAffectResponse response = service.batchToPool(request, USER_ID, ORG_ID);

        assertEquals(0, response.getSuccess());
        assertEquals(2, response.getFail());
        verifyNoInteractions(leadPoolService, extLeadMapper, ownerHistoryService, logService, noticeSendService);
    }

    @Test
    void leadsAlreadyInThePoolAreSkippedAndCountedAsFail() {
        Lead inPool = lead("clue-1");
        inPool.setInSharedPool(true);
        when(leadMapper.selectListByLambda(any())).thenReturn(List.of(inPool, lead("clue-2")));

        BatchAffectResponse response = service.batchToPool(request, USER_ID, ORG_ID);

        verify(extLeadMapper, never()).moveToPool(argThat(lead -> "clue-1".equals(lead.getId())));
        verify(extLeadMapper).moveToPool(argThat(lead -> "clue-2".equals(lead.getId())));
        assertEquals(1, response.getSuccess());
        assertEquals(1, response.getFail());
    }

    private Lead lead(String id) {
        Lead lead = new Lead();
        lead.setId(id);
        lead.setName("clue-" + id);
        lead.setOwner(OWNER);
        return lead;
    }

    private LeadPool pool(String id, String name) {
        LeadPool pool = new LeadPool();
        pool.setId(id);
        pool.setName(name);
        pool.setOrganizationId(ORG_ID);
        return pool;
    }
}
