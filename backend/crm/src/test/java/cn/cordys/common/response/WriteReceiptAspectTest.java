package cn.cordys.common.response;

import cn.cordys.common.domain.BaseModel;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.domain.BaseResourceField;
import cn.cordys.common.dto.BatchUpdateDbParam;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.mapper.WriteReceiptMapper;
import cn.cordys.common.mapper.WriteReceiptMapper.Module;
import cn.cordys.common.mapper.WriteReceiptMapper.State;
import cn.cordys.common.response.handler.ResultHolder;
import cn.cordys.common.response.handler.ResultResponseBodyAdvice;
import cn.cordys.common.response.handler.WriteReceipt;
import cn.cordys.common.response.handler.WriteReceipt.Action;
import cn.cordys.common.response.handler.WriteReceipt.Item;
import cn.cordys.common.response.handler.WriteReceipt.Status;
import cn.cordys.common.util.JSON;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.approval.domain.ApprovalInstance;
import cn.cordys.crm.customer.dto.request.CustomerAddRequest;
import cn.cordys.crm.customer.dto.request.CustomerUpdateRequest;
import cn.cordys.crm.system.dto.request.ResourceBatchEditRequest;
import cn.cordys.crm.system.dto.response.BatchAffectReasonResponse;
import cn.cordys.security.SessionUtils;
import org.aspectj.lang.ProceedingJoinPoint;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.HandlerMapping;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class WriteReceiptAspectTest {

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final WriteReceiptMapper mapper = mock(WriteReceiptMapper.class);
    private final ProceedingJoinPoint call = mock(ProceedingJoinPoint.class);
    private final WriteReceiptAspect aspect = new WriteReceiptAspect(mapper);
    private MockedStatic<SessionUtils> session;

    @BeforeEach
    void setUp() {
        session = mockStatic(SessionUtils.class);
        session.when(SessionUtils::getUserId).thenReturn("user");
        OrganizationContext.setOrganizationId("org");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
        OrganizationContext.clear();
        session.close();
    }

    @Test
    void missingAgentAuthorizationCannotFallBackToNormalBusinessSubmission() {
        request.addHeader(WriteReceipt.HEADER, WriteReceipt.AGENT);
        request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/account/add");
        assertThrows(GenericException.class, () -> aspect.collect(call));
        verifyNoInteractions(call, mapper);
    }

    private void prepare(String path, Object arg) {
        request.addHeader(WriteReceipt.HEADER, "1");
        request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, path);
        when(call.getArgs()).thenReturn(new Object[] { arg });
    }

    private State state(String id, String approval) {
        return new State(id, "user", 1L, "user", 1L, approval, null);
    }

    private void approve(String id, String status) {
        ApprovalInstance instance = new ApprovalInstance();
        instance.setResourceId(id);
        instance.setApprovalStatus(status);
        WriteReceiptEvidence.approvalExpected(id);
        WriteReceiptEvidence.approvalCreated(instance, 1);
    }

    private ResultHolder wrap(Object result) {
        return (ResultHolder) new ResultResponseBodyAdvice().beforeBodyWrite(result, mock(MethodParameter.class),
                MediaType.APPLICATION_JSON, JacksonJsonHttpMessageConverter.class,
                new ServletServerHttpRequest(request), null);
    }

    private WriteReceipt execute() throws Throwable {
        Object result = aspect.collect(call);
        verify(call).proceed();
        assertThat(request.getAttribute(WriteReceiptEvidence.KEY)).isNull();
        return wrap(result).getWriteReceipt();
    }

    @Test
    void legacyRequestDoesNotReadOrExposeOptionalFields() throws Throwable {
        request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/account/delete/{id}");
        assertThat(execute()).isNull();
        verifyNoInteractions(mapper);
        ResultHolder original = new ResultHolder(100500, "original", List.of("message"), null);
        original.setReasonCode("DUPLICATE_VALUE");
        assertThat(JSON.toJSONString(wrap(original))).doesNotContain("writeReceipt", "reasonCode")
                .contains("original", "message");
        request.addHeader(WriteReceipt.HEADER, "1");
        assertThat(wrap(original).getReasonCode()).isEqualTo("DUPLICATE_VALUE");
    }

    @Test
    void failureIsPropagatedOnceWithoutLeavingEvidence() throws Throwable {
        prepare("/account/add", new Object());
        var failure = new IllegalStateException("business failure");
        when(call.proceed()).thenThrow(failure);
        assertThat(assertThrows(IllegalStateException.class, () -> aspect.collect(call))).isSameAs(failure);
        verify(call).proceed();
        assertThat(request.getAttribute(WriteReceiptEvidence.KEY)).isNull();
        assertThat(wrap(null).getWriteReceipt()).isNull();
        verifyNoInteractions(mapper);
    }

    @Test
    void deletedMissingForbiddenAndApprovalRecordsAreReportedSeparately() throws Throwable {
        List<String> permitted = List.of("deleted", "pending", "denied", "unknown", "absent", "auto");
        List<String> ids = List.of("deleted", "pending", "denied", "unknown", "absent", "auto", "filtered");
        prepare("/account/batch/delete", ids);
        when(mapper.selectStates(Module.ACCOUNT, "org", ids, false)).thenReturn(ids.stream()
                .filter(id -> !"absent".equals(id)).map(id -> state(id, "NONE")).toList());
        when(mapper.selectStates(Module.ACCOUNT, "org", permitted, false)).thenReturn(List.of(
                state("pending", "APPROVING"), state("denied", "UNAPPROVED")));
        when(call.proceed()).thenAnswer(invocation -> {
            WriteReceiptEvidence.batchDeleteEligible(permitted);
            approve("pending", "APPROVING");
            approve("denied", "UNAPPROVED");
            WriteReceiptEvidence.approvalExpected("unknown");
            approve("auto", "APPROVED");
            return null;
        });
        assertThat(execute()).isEqualTo(new WriteReceipt(1, Action.DELETE, "account", List.of(
                new Item("deleted", Status.APPLIED, null),
                new Item("pending", Status.APPROVAL_PENDING, null),
                new Item("denied", Status.REJECTED, "APPROVAL_REJECTED"),
                new Item("unknown", Status.UNKNOWN, null),
                new Item("absent", Status.UNKNOWN, null),
                new Item("auto", Status.APPLIED, null),
                new Item("filtered", Status.UNKNOWN, null))));
    }

    @Test
    void readFailureIsNotProofOfDeletion() throws Throwable {
        prepare("/follow/plan/delete/{id}", "id");
        when(mapper.selectStates(Module.FOLLOW_PLAN, "org", List.of("id"), false))
                .thenReturn(List.of(state("id", null))).thenThrow(new IllegalStateException("sensitive"));
        assertThat(execute()).isEqualTo(new WriteReceipt(1, Action.DELETE, "follow-plan",
                List.of(new Item("id", Status.UNKNOWN, null))));
    }

    @Test
    void uncommittedApprovalDoesNotConfirmAnOldApprovingStatus() throws Throwable {
        prepare("/account/delete/{id}", "id");
        when(mapper.selectStates(Module.ACCOUNT, "org", List.of("id"), false))
                .thenReturn(List.of(state("id", "APPROVING")));
        when(call.proceed()).thenAnswer(invocation -> {
            TransactionSynchronizationManager.initSynchronization();
            try {
                approve("id", "APPROVING");
            } finally {
                TransactionSynchronizationManager.clearSynchronization();
            }
            return null;
        });
        assertThat(execute().items()).containsExactly(new Item("id", Status.UNKNOWN, null));
    }

    @ParameterizedTest
    @ValueSource(strings = { "add", "update", "batch/update" })
    void rejectionDoesNotProveFieldRollback(String endpoint) throws Throwable {
        BaseModel row = new BaseModel();
        row.setId("id");
        var batch = new ResourceBatchEditRequest();
        batch.setIds(List.of("id"));
        prepare("/account/" + endpoint, endpoint.startsWith("batch") ? batch : row);
        when(mapper.selectStates(Module.ACCOUNT, "org", List.of("id"), false))
                .thenReturn(List.of(state("id", "UNAPPROVED")));
        when(call.proceed()).thenAnswer(invocation -> {
            approve("id", "UNAPPROVED");
            return row;
        });
        assertThat(execute().items()).containsExactly(new Item("id", Status.UNKNOWN, "APPROVAL_REJECTED"));
    }

    @Test
    void batchRequiresMatchingSubmittedIdsAndTimestamps() throws Throwable {
        var edit = new ResourceBatchEditRequest();
        var ids = List.of("changed", "stale", "filtered");
        edit.setIds(ids);
        prepare("/lead/batch/update", edit);
        long now = System.currentTimeMillis() + 1000;
        when(mapper.selectStates(Module.LEAD, "org", ids, false))
                .thenReturn(ids.stream().map(id -> state(id, null)).toList())
                .thenReturn(List.of(new State("changed", "user", 1L, "user", now, null, null),
                        state("stale", null), new State("filtered", "user", 1L, "user", now, null, null)));
        when(call.proceed()).thenAnswer(invocation -> {
            var params = new BatchUpdateDbParam();
            params.setIds(List.of("changed", "stale"));
            params.setUpdateTime(now);
            WriteReceiptEvidence.batchUpdated(params);
            return BatchAffectReasonResponse.builder().success(2).fail(1).build();
        });
        assertThat(execute().items()).containsExactly(new Item("changed", Status.APPLIED, null),
                new Item("stale", Status.UNKNOWN, null), new Item("filtered", Status.UNKNOWN, null));
    }

    @Test
    void transferChecksOwnerAndDistinguishesSkippedIds() throws Throwable {
        var edit = new ResourceBatchEditRequest();
        var ids = List.of("changed", "same", "failed");
        edit.setIds(ids);
        prepare("/account/batch/update", edit);
        when(mapper.selectStates(Module.ACCOUNT, "org", ids, false))
                .thenReturn(ids.stream().map(id -> state(id, null)).toList());
        when(mapper.selectStates(Module.ACCOUNT, "org", ids, true)).thenReturn(List.of(
                new State("changed", "user", 1L, "user", 1L, null, "owner"),
                new State("same", "user", 1L, "user", 1L, null, "owner"),
                state("failed", null)));
        when(call.proceed()).thenAnswer(invocation -> {
            WriteReceiptEvidence.transferred(ids, List.of("changed", "failed"), "owner");
            return BatchAffectReasonResponse.builder().success(2).skip(1).build();
        });
        assertThat(execute().items()).containsExactly(new Item("changed", Status.APPLIED, null),
                new Item("same", Status.UNCHANGED, null), new Item("failed", Status.UNKNOWN, null));
    }
    @ParameterizedTest
    @CsvSource({
            "dynamic,stored,APPLIED",
            "different,stored,UNKNOWN",
            "dynamic,,UNKNOWN"
    })
    void skippedOrClearedDynamicFieldRequiresItsOwnWriteEvidence(String writtenId, String value, Status expected)
            throws Throwable {
        CustomerUpdateRequest edit = new CustomerUpdateRequest();
        edit.setId("id");
        BaseModuleFieldValue field = new BaseModuleFieldValue();
        field.setFieldId("dynamic");
        field.setFieldValue(value);
        edit.setModuleFields(List.of(field));
        prepare("/account/update", edit);
        long now = System.currentTimeMillis() + 1000;
        when(mapper.selectStates(Module.ACCOUNT, "org", List.of("id"), false))
                .thenReturn(List.of(state("id", "NONE")))
                .thenReturn(List.of(new State("id", "user", 1L, "user", now, "NONE", null)));
        when(call.proceed()).thenAnswer(invocation -> {
            var written = new BaseResourceField();
            written.setFieldId(writtenId);
            written.setResourceId("id");
            written.setFieldValue(value);
            if (value == null) {
                WriteReceiptEvidence.fieldUpdated(written, 1);
            } else {
                WriteReceiptEvidence.fieldsInserted(List.of(written), 1);
            }
            BaseModel row = new BaseModel();
            row.setId("id");
            row.setUpdateTime(now);
            return row;
        });
        String reasonCode = expected == Status.UNKNOWN ? "FIELD_WRITE_UNCONFIRMED" : null;
        assertThat(execute().items()).containsExactly(new Item("id", expected, reasonCode));
    }

    @Test
    void poolDeleteWithZeroSuccessCannotClaimDeletion() throws Throwable {
        prepare("/pool/lead/batch-delete", List.of("id"));
        when(mapper.selectStates(Module.POOL_LEAD, "org", List.of("id"), false))
                .thenReturn(List.of(state("id", "NONE"))).thenReturn(List.of());
        when(call.proceed()).thenAnswer(invocation -> {
            WriteReceiptEvidence.batchDeleteEligible(List.of("id"));
            return BatchAffectReasonResponse.builder().success(0).fail(1).build();
        });
        assertThat(execute().items()).containsExactly(new Item("id", Status.UNKNOWN, null));
    }

    @ParameterizedTest
    @CsvSource({
            "/account/contact,CONTACT,contact",
            "/contract/payment-plan,CONTRACT_PAYMENT_PLAN,contract-payment-plan",
            "/contract/payment-record,CONTRACT_PAYMENT_RECORD,contract-payment-record",
            "/product,PRODUCT,product"
    })
    void deleteUsesOnlyRecordsSelectedForTheBatch(String root, Module module, String protocol) throws Throwable {
        var ids = List.of("processed", "skipped");
        prepare(root + "/batch/delete", ids);
        when(mapper.selectStates(module, "org", ids, false))
                .thenReturn(List.of(state("processed", null), state("skipped", null)));
        when(mapper.selectStates(module, "org", List.of("processed"), false)).thenReturn(List.of());
        when(call.proceed()).thenAnswer(invocation -> {
            BaseModel selected = new BaseModel();
            selected.setId("processed");
            WriteReceiptEvidence.batchDeleted(List.of(selected));
            return null;
        });
        assertThat(execute()).isEqualTo(new WriteReceipt(1, Action.DELETE, protocol,
                List.of(new Item("processed", Status.APPLIED, null), new Item("skipped", Status.UNKNOWN, null))));
    }

    @Test
    void customFormDefinitionsRequireDedicatedVerification() throws Throwable {
        prepare("/custom-form/delete/{id}", "id");
        assertThat(execute()).isNull();
        verifyNoInteractions(mapper);
    }

    @Test
    void createWithANonEmptyUnknownFieldIsNotConfirmed() throws Throwable {
        CustomerAddRequest create = new CustomerAddRequest();
        var missing = new BaseModuleFieldValue();
        missing.setFieldId("removed");
        missing.setFieldValue("not-empty");
        create.setModuleFields(List.of(missing));
        prepare("/account/add", create);
        long now = System.currentTimeMillis() + 1000;
        BaseModel row = new BaseModel();
        row.setId("generated-id");
        row.setUpdateTime(now);
        row.setCreateTime(now);
        when(mapper.selectStates(Module.ACCOUNT, "org", List.of("generated-id"), false))
                .thenReturn(List.of(new State("generated-id", "user", now, "user", now, "NONE", null)));
        when(call.proceed()).thenReturn(row);
        assertThat(execute().items()).containsExactly(new Item("generated-id", Status.UNKNOWN, "FIELD_WRITE_UNCONFIRMED"));
    }

    @Test
    void createSkipsEmptyPlaceholdersAndReturnsPendingWhenApprovalIsRequired() throws Throwable {
        CustomerAddRequest create = new CustomerAddRequest();
        var empty = new BaseModuleFieldValue();
        empty.setFieldId("null-placeholder");
        var emptyList = new BaseModuleFieldValue();
        emptyList.setFieldId("empty-list-placeholder");
        emptyList.setFieldValue(List.of());
        create.setModuleFields(List.of(empty, emptyList));
        prepare("/account/add", create);
        long now = System.currentTimeMillis() + 1000;
        BaseModel row = new BaseModel();
        row.setId("generated-id");
        row.setUpdateTime(now);
        row.setCreateTime(now);
        when(mapper.selectStates(Module.ACCOUNT, "org", List.of("generated-id"), false))
                .thenReturn(List.of(new State("generated-id", "user", now, "user", now, "PENDING", null)));
        when(call.proceed()).thenReturn(row);
        assertThat(execute()).isEqualTo(new WriteReceipt(1, Action.CREATE, "account",
                List.of(new Item("generated-id", Status.APPROVAL_REQUIRED, null))));
    }
}
