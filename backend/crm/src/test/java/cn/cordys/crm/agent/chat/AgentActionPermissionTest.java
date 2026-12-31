package cn.cordys.crm.agent.chat;

import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.permission.PermissionUtils;
import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.crm.agent.domain.AgentChatDispatch.Key;
import cn.cordys.crm.agent.dto.AgentActionRequest;
import cn.cordys.crm.agent.dto.AgentActionRequest.Item;
import cn.cordys.crm.agent.mapper.ExtAgentWriteActionMapper;
import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AgentActionPermissionTest {
    private static final String TOKEN = "a".repeat(32);
    private final ExtAgentWriteActionMapper actions = mock(ExtAgentWriteActionMapper.class);
    private final AgentChatDispatchService dispatches = mock(AgentChatDispatchService.class);
    private final AgentActionService service = new AgentActionService(actions, dispatches, null,
            new ResourcePermissionService());

    @ParameterizedTest
    @CsvSource({
            "create,create," + PermissionConstants.LEAD_MANAGEMENT_ADD,
            "update,update," + PermissionConstants.LEAD_MANAGEMENT_UPDATE,
            "batch_update,update," + PermissionConstants.LEAD_MANAGEMENT_UPDATE,
            "batch_update,batch_update," + PermissionConstants.LEAD_MANAGEMENT_UPDATE,
            "delete,delete," + PermissionConstants.LEAD_MANAGEMENT_DELETE
    })
    void rejectsReadOnlyLeadWritesBeforeRegistrationAndAcceptsTheRequiredPermission(
            String action, String itemAction, String permission) {
        String arguments = switch (itemAction) {
            case "create" -> "{\"module\":\"lead\"}";
            case "update" -> "{\"module\":\"lead\",\"id\":\"a\"}";
            case "batch_update" -> "{\"module\":\"lead\",\"ids\":[\"a\"]}";
            case "delete" -> "{\"module\":\"lead\",\"recordIds\":[\"a\"]}";
            default -> throw new AssertionError(itemAction);
        };
        var item = new Item("crm_record_" + itemAction, arguments,
                action.equals("create") ? Map.of() : Map.of("a", 1L));
        var request = proposal("crm_record_" + action, item);
        try (var roles = mockStatic(PermissionUtils.class)) {
            var denied = assertThrows(GenericException.class, () -> service.register(request, TOKEN, "user", "org"));
            assertEquals(CrmHttpResultCode.FORBIDDEN, denied.getErrorCode());
            verify(actions, never()).register(anyLong(), any(), any(), any(), anyLong(), anyLong());
            verify(actions, never()).insertItems(any(), any());

            roles.when(() -> PermissionUtils.hasPermission(permission)).thenReturn(true);
            assertNotNull(service.register(request, TOKEN, "user", "org").writeId());
        }
    }

    @Test
    void invalidDispatchIsRejectedBeforeLookingUpPermissions() {
        var request = proposal("crm_record_create", new Item("crm_record_create", "{\"module\":\"lead\"}", Map.of()));
        String wrongToken = "b".repeat(32);
        when(actions.lockDispatch(new Key("org", "user", "request"), request, DigestUtils.sha256Hex(wrongToken)))
                .thenReturn(null);
        try (var roles = mockStatic(PermissionUtils.class)) {
            var invalid = assertThrows(GenericException.class,
                    () -> service.register(request, wrongToken, "user", "org"));
            assertNull(invalid.getErrorCode());
            roles.verifyNoInteractions();
            verifyNoInteractions(dispatches);
        }
    }

    @Test
    void leavesOtherModulesWithAlternativePermissionsToTheirBusinessEndpoints() {
        var item = new Item("crm_record_create", "{\"module\":\"contract-payment-record\"}", Map.of());
        var request = proposal(item.tool(), item);
        try (var roles = mockStatic(PermissionUtils.class)) {
            assertNotNull(service.register(request, TOKEN, "user", "org").writeId());
            roles.verifyNoInteractions();
        }
    }

    private AgentActionRequest proposal(String tool, Item item) {
        var request = new AgentActionRequest("request", "conversation", "c".repeat(32), 1, "proposal", "dialog",
                tool, "{}", List.of(item));
        when(actions.lockDispatch(new Key("org", "user", "request"), request, DigestUtils.sha256Hex(TOKEN)))
                .thenReturn(1L);
        return request;
    }
}
