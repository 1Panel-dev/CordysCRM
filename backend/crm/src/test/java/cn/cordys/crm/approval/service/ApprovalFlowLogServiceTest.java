package cn.cordys.crm.approval.service;

import cn.cordys.common.dto.JsonDifferenceDTO;
import cn.cordys.common.util.Translator;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mockStatic;

class ApprovalFlowLogServiceTest {

    @ParameterizedTest
    @ValueSource(strings = { "AUTO_PASS", "AUTO_REJECT" })
    void logsAutomaticApprovalCommentChanges(String approvalType) {
        JsonDifferenceDTO nodes = new JsonDifferenceDTO();
        nodes.setOldValue(List.of(Map.of("number", "NODE002", "approvalType", approvalType,
                "autoApprovalComment", "原审批意见")));
        nodes.setNewValue(List.of(Map.of("number", "NODE002", "approvalType", approvalType,
                "autoApprovalComment", "新审批意见")));

        try (var translator = mockStatic(Translator.class, invocation -> invocation.getArgument(0))) {
            List<JsonDifferenceDTO> changes = ReflectionTestUtils.invokeMethod(new ApprovalFlowLogService(),
                    "handleNodesDifference", nodes);

            assertEquals(1, changes.size());
            JsonDifferenceDTO change = changes.getFirst();
            assertEquals("approval_flow.log.process_setup-NODE002-log.autoApprovalComment", change.getColumnName());
            assertEquals("modified", change.getType());
            assertEquals("原审批意见", change.getOldValueName());
            assertEquals("新审批意见", change.getNewValueName());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "   ", "null" })
    void skipsBlankTypesWhenClearingCcAndSettingApprover(String blankType) {
        JsonDifferenceDTO nodes = new JsonDifferenceDTO();
        nodes.setOldValue(List.of(Map.of("number", "NODE017", "ccType", "SUPERIOR", "approverType", blankType)));
        nodes.setNewValue(List.of(Map.of("number", "NODE017", "ccType", blankType, "approverType", "MEMBER")));

        try (var translator = mockStatic(Translator.class, invocation -> invocation.getArgument(0))) {
            List<JsonDifferenceDTO> changes = ReflectionTestUtils.invokeMethod(new ApprovalFlowLogService(),
                    "handleNodesDifference", nodes);

            assertEquals(2, changes.size());
            JsonDifferenceDTO cc = changes.stream().filter(diff -> "SUPERIOR".equals(diff.getOldValue()))
                    .findFirst().orElseThrow();
            assertEquals("approval_flow.approver_type.superior", cc.getOldValueName());
            assertNull(cc.getNewValueName());
            JsonDifferenceDTO approver = changes.stream().filter(diff -> "MEMBER".equals(diff.getNewValue()))
                    .findFirst().orElseThrow();
            assertNull(approver.getOldValueName());
            assertEquals("approval_flow.approver_type.member", approver.getNewValueName());
        }
    }
}
