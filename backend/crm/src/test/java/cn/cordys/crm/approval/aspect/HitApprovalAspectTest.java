package cn.cordys.crm.approval.aspect;

import cn.cordys.common.constants.FormKey;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.approval.annotation.HitApproval;
import cn.cordys.crm.approval.constants.ExecuteTimingEnum;
import cn.cordys.crm.approval.domain.ApprovalFlow;
import cn.cordys.crm.approval.dto.ApprovalPushParam;
import cn.cordys.crm.approval.dto.response.ApprovalPushResponse;
import cn.cordys.crm.approval.service.ApprovalFlowService;
import cn.cordys.crm.approval.service.ApprovalResourceService;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class HitApprovalAspectTest {

    private HitApprovalAspect aspect;
    private ApprovalResourceService resourceService;
    private MockHttpServletRequest request;
    private ApprovalPushParam param;

    @BeforeEach
    void setUp() {
        aspect = new HitApprovalAspect();
        resourceService = mock(ApprovalResourceService.class);
        ReflectionTestUtils.setField(aspect, "approvalResourceService", resourceService);
        request = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        param = ApprovalPushParam.builder().resourceId("resource-1").formKey("custom-form-1")
                .orgId("org-1").userId("user-1").executeTimingEnum(ExecuteTimingEnum.UPDATE).build();
    }

    @AfterEach
    void tearDown() {
        OrganizationContext.clear();
        RequestContextHolder.resetRequestAttributes();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void ordinaryUpdateChecksApprovalFlowAndSubmits() throws Throwable {
        OrganizationContext.setOrganizationId("org-1");
        ApprovalFlowService flowService = mock(ApprovalFlowService.class);
        ReflectionTestUtils.setField(aspect, "approvalFlowService", flowService);
        ApprovalFlow flow = new ApprovalFlow();
        flow.setUpdateExecute(true);
        when(flowService.getEnabledFlow(FormKey.CLUE.getKey(), "org-1")).thenReturn(flow);
        when(resourceService.isResourceApproved(FormKey.CLUE, "resource-1")).thenReturn(true);
        when(resourceService.pushInNewTransaction(any())).thenReturn(new ApprovalPushResponse());

        aspect.handleHitApproval(updateJoinPoint());

        verify(resourceService).pushInNewTransaction(any());
    }

    @Test
    void snapshotRevertSkipsOnlyTheScopedUpdate() throws Throwable {
        OrganizationContext.setOrganizationId("org-1");
        ApprovalFlowService flowService = mock(ApprovalFlowService.class);
        ReflectionTestUtils.setField(aspect, "approvalFlowService", flowService);
        ProceedingJoinPoint update = updateJoinPoint();

        HitApprovalAspect.executeSnapshotRevert(
                () -> assertDoesNotThrow(() -> {
                    aspect.handleHitApproval(update);
                }));

        verify(update).proceed();
        verifyNoInteractions(flowService, resourceService);
        aspect.handleHitApproval(update);
        verify(flowService).getEnabledFlow(FormKey.CLUE.getKey(), "org-1");
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void approvalEditWritesOnlyWithAuthorizedTask(boolean authorized) throws Throwable {
        OrganizationContext.setOrganizationId("org-1");
        request.setParameter("approvalTaskId", "task-1");
        ResourcePermissionService permissions = mock(ResourcePermissionService.class);
        ReflectionTestUtils.setField(aspect, "resourcePermissionService", permissions);
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        SimpleTransactionStatus status = new SimpleTransactionStatus();
        when(transactions.getTransaction(any())).thenReturn(status);
        ReflectionTestUtils.setField(aspect, "transactionTemplate", new TransactionTemplate(transactions));
        when(permissions.canEditDuringApproval("task-1", "resource-1", FormKey.CLUE.getKey(),
                "user-1", "org-1", true)).thenReturn(authorized);
        ProceedingJoinPoint update = updateJoinPoint();

        if (authorized) {
            aspect.handleHitApproval(update);
            verify(update).proceed();
            verify(transactions).commit(status);
        } else {
            assertThrows(GenericException.class, () -> aspect.handleHitApproval(update));
            verify(update, never()).proceed();
            verify(transactions).rollback(status);
        }
        verifyNoInteractions(resourceService);
    }

    private ProceedingJoinPoint updateJoinPoint() throws NoSuchMethodException {
        ProceedingJoinPoint joinPoint = mock(ProceedingJoinPoint.class);
        MethodSignature signature = mock(MethodSignature.class);
        when(joinPoint.getSignature()).thenReturn(signature);
        when(signature.getMethod()).thenReturn(getClass().getDeclaredMethod("update", String.class, String.class));
        when(joinPoint.getArgs()).thenReturn(new Object[] { "resource-1", "user-1" });
        return joinPoint;
    }

    @HitApproval(formKey = FormKey.CLUE, executeType = ExecuteTimingEnum.UPDATE,
            resourceId = "{#resourceId}", operatorId = "{#userId}")
    private void update(String resourceId, String userId) {
    }

    @ParameterizedTest
    @CsvSource({ "false,false", "false,true", "true,false", "true,true" })
    void updateResubmissionPushesAfterCommitWithoutAddingHttpResponseFlag(boolean transactionActive, boolean invalid) {
        ApprovalPushResponse result = new ApprovalPushResponse();
        result.setResubmitNodeInvalid(invalid);
        when(resourceService.pushInNewTransaction(param)).thenReturn(result);
        if (transactionActive) {
            TransactionSynchronizationManager.initSynchronization();
        }

        ReflectionTestUtils.invokeMethod(aspect, "pushAfterCommit", param);

        if (transactionActive) {
            verifyNoInteractions(resourceService);
            assertNull(request.getAttribute(ApprovalPushResponse.class.getName()));
            TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        }
        verify(resourceService).pushInNewTransaction(param);
        assertNull(request.getAttribute(ApprovalPushResponse.class.getName()));
    }

    @Test
    void rolledBackUpdateDoesNotPushOrReportFallback() {
        TransactionSynchronizationManager.initSynchronization();

        ReflectionTestUtils.invokeMethod(aspect, "pushAfterCommit", param);
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(synchronization -> synchronization
                        .afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

        verifyNoInteractions(resourceService);
        assertNull(request.getAttribute(ApprovalPushResponse.class.getName()));
    }

    @Test
    void updateWithoutHttpRequestStillPushesWhenResubmitNodeIsMissing() {
        RequestContextHolder.resetRequestAttributes();
        ApprovalPushResponse result = new ApprovalPushResponse();
        result.setResubmitNodeInvalid(true);
        when(resourceService.pushInNewTransaction(param)).thenReturn(result);

        ReflectionTestUtils.invokeMethod(aspect, "pushAfterCommit", param);

        verify(resourceService).pushInNewTransaction(param);
    }

    @Test
    void deleteApprovalDoesNotReportUpdateResubmissionFallback() {
        param.setExecuteTimingEnum(ExecuteTimingEnum.DELETE);
        ApprovalPushResponse result = new ApprovalPushResponse();
        result.setResubmitNodeInvalid(true);
        when(resourceService.pushInNewTransaction(param)).thenReturn(result);

        ReflectionTestUtils.invokeMethod(aspect, "pushAfterCommit", param);

        verify(resourceService).pushInNewTransaction(param);
        assertNull(request.getAttribute(ApprovalPushResponse.class.getName()));
    }
}
