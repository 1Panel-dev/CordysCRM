package cn.cordys.common.response;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.mapper.ExtAgentWriteReceiptMapper;
import cn.cordys.common.mapper.ExtAgentWriteReceiptMapper.Authorization;
import cn.cordys.common.mapper.ExtAgentWriteReceiptMapper.Version;
import cn.cordys.common.mapper.WriteReceiptMapper.Module;
import cn.cordys.common.response.handler.WriteReceipt.Action;
import cn.cordys.crm.follow.domain.FollowUpRecord;
import cn.cordys.crm.follow.dto.request.FollowUpRecordAddRequest;
import org.apache.commons.codec.digest.DigestUtils;
import org.aspectj.lang.ProceedingJoinPoint;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AgentWriteGuardTest {
    private static final String ID = "a".repeat(32);
    private static final String TOKEN = "b".repeat(64);
    private static final String DIGEST = "c".repeat(64);
    private static final String HEADER = ID + ":0:" + TOKEN + ":" + DIGEST;
    private static final String TOOL = "crm_record_update";
    private static final String HASH = DigestUtils.sha256Hex(TOKEN + ":" + TOOL + ":" + DIGEST);
    private static final List<String> TARGETS = List.of("customer");

    private final ExtAgentWriteReceiptMapper mapper = mock(ExtAgentWriteReceiptMapper.class);
    private final AgentWriteGuard guard = new AgentWriteGuard(mapper);
    private final ProceedingJoinPoint call = mock(ProceedingJoinPoint.class);

    @Test
    void savesLocalReceiptOnlyAfterOriginalBusinessChecksAndCall() throws Throwable {
        var auth = new Authorization(TOOL, "ACCOUNT", HASH, "{\"customer\":51}", Long.MAX_VALUE);
        when(mapper.lockItem("org", "user", ID, 0)).thenReturn(auth);
        when(mapper.lockTargets(Module.ACCOUNT, "org", TARGETS)).thenReturn(List.of(new Version("customer", 51L)));
        Object result = new Object();
        when(call.proceed()).thenReturn(result);
        assertSame(result, guard.submit(call, HEADER, "org", "user", Module.ACCOUNT, Action.UPDATE, TARGETS));
        var order = inOrder(mapper, call);
        order.verify(mapper).lockItem("org", "user", ID, 0);
        order.verify(mapper).consumed(ID, 0, TARGETS);
        order.verify(mapper).lockTargets(Module.ACCOUNT, "org", TARGETS);
        order.verify(call).proceed();
        order.verify(mapper).record(eq(ID), eq(0), eq(TARGETS), isNull(), anyLong());
    }

    @ParameterizedTest
    @ValueSource(strings = {"cancelled", "module", "proof", "changed", "consumed", "expired", "unknown", "target"})
    void mismatchNeverExecutesBusinessWrite(String fault) {
        var auth = new Authorization(TOOL, fault.equals("module") ? "LEAD" : "ACCOUNT",
                fault.equals("proof") ? "wrong" : HASH, fault.equals("target") ? "{\"other\":51}" : "{\"customer\":51}",
                fault.equals("expired") ? 1 : Long.MAX_VALUE);
        when(mapper.lockItem("org", "user", ID, 0)).thenReturn(fault.equals("cancelled") ? null : auth);
        when(mapper.consumed(ID, 0, TARGETS)).thenReturn(fault.equals("consumed") ? 1 : 0);
        when(mapper.lockTargets(Module.ACCOUNT, "org", TARGETS)).thenReturn(fault.equals("unknown")
                ? List.of() : List.of(new Version("customer", fault.equals("changed") ? 52L : 51L)));
        assertThrows(GenericException.class, () -> guard.submit(
                call, HEADER, "org", "user", Module.ACCOUNT, Action.UPDATE, TARGETS));
        verifyNoInteractions(call);
    }

    private void prepareRecord(String planId, String versions) {
        var request = new FollowUpRecordAddRequest();
        request.setSourcePlanId(planId);
        when(call.getArgs()).thenReturn(new Object[]{request});
        String tool = "crm_record_create";
        String hash = DigestUtils.sha256Hex(TOKEN + ":" + tool + ":" + DIGEST);
        when(mapper.lockItem("org", "user", ID, 0))
                .thenReturn(new Authorization(tool, "FOLLOW_RECORD", hash, versions, Long.MAX_VALUE));
    }

    @Test
    void conversionLocksSourcePlanAndReceiptsTheNewRecord() throws Throwable {
        prepareRecord("plan", "{\"plan\":51}");
        when(mapper.lockTargets(Module.FOLLOW_PLAN, "org", List.of("plan")))
                .thenReturn(List.of(new Version("plan", 51L)));
        var record = new FollowUpRecord();
        record.setId("record");
        when(call.proceed()).thenReturn(record);
        assertSame(record, guard.submit(call, HEADER, "org", "user", Module.FOLLOW_RECORD, Action.CREATE, List.of()));
        var order = inOrder(mapper, call);
        order.verify(mapper).lockTargets(Module.FOLLOW_PLAN, "org", List.of("plan"));
        order.verify(call).proceed();
        order.verify(mapper).record(eq(ID), eq(0), eq(List.of("")), eq("record"), anyLong());
    }

    @ParameterizedTest
    @ValueSource(strings = {"omitted", "substituted", "changed", "unapproved"})
    void conversionRejectsUnconfirmedOrChangedPlans(String fault) throws Throwable {
        prepareRecord(switch (fault) {
            case "omitted" -> null;
            case "substituted" -> "other";
            default -> "plan";
        }, fault.equals("unapproved") ? "{}" : "{\"plan\":51}");
        when(mapper.lockTargets(Module.FOLLOW_PLAN, "org", List.of("plan")))
                .thenReturn(List.of(new Version("plan", 52L)));
        assertThrows(GenericException.class, () ->
                guard.submit(call, HEADER, "org", "user", Module.FOLLOW_RECORD, Action.CREATE, List.of()));
        verify(call, never()).proceed();
    }

    @Test
    void onlyIndividualDeletesCanConsumePartOfAnApprovedBatch() {
        var versions = Map.of("a", 1L, "b", 2L);
        assertTrue(AgentWriteGuard.matches(Action.DELETE, List.of("a"), versions));
        assertFalse(AgentWriteGuard.matches(Action.DELETE, List.of("other"), versions));
        assertFalse(AgentWriteGuard.matches(Action.BATCH_UPDATE, List.of("a"), versions));
        assertTrue(AgentWriteGuard.matches(Action.BATCH_UPDATE, List.of("b", "a"), versions));
        assertTrue(AgentWriteGuard.matches(Action.CREATE, List.of(), Map.of()));
    }
}
