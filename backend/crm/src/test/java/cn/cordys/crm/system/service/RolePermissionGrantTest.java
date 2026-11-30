package cn.cordys.crm.system.service;

import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.common.constants.InternalRole;
import cn.cordys.common.constants.InternalUser;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.crm.system.domain.Role;
import cn.cordys.crm.system.domain.RolePermission;
import cn.cordys.crm.system.domain.UserRole;
import cn.cordys.crm.system.dto.request.PermissionUpdateRequest;
import cn.cordys.crm.system.dto.request.RoleAddRequest;
import cn.cordys.crm.system.dto.request.RoleUpdateRequest;
import cn.cordys.crm.system.dto.response.RoleGetResponse;
import cn.cordys.crm.system.mapper.ExtRoleMapper;
import cn.cordys.crm.system.mapper.ExtUserRoleMapper;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static cn.cordys.common.constants.PermissionConstants.SYSTEM_ROLE_READ;
import static cn.cordys.common.constants.PermissionConstants.SYSTEM_ROLE_UPDATE;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class RolePermissionGrantTest {
    private static final String ORG = "org";
    private static final String OTHER_ORG = "other-org";
    private static final String OPERATOR = "operator";
    private static final String OPERATOR_ROLE = "operator-role";
    private static final String TARGET_ROLE = "target-role";

    private final RoleService service = spy(new RoleService());
    private final BaseMapper<Role> roles = mock(BaseMapper.class);
    private final BaseMapper<UserRole> userRoles = mock(BaseMapper.class);
    private final BaseMapper<RolePermission> permissions = mock(BaseMapper.class);
    private final ExtRoleMapper extRoles = mock(ExtRoleMapper.class);

    @BeforeEach
    void setUp() {
        OperationLogContext.putEmptySpan();
        ReflectionTestUtils.setField(service, "roleMapper", roles);
        ReflectionTestUtils.setField(service, "userRoleMapper", userRoles);
        ReflectionTestUtils.setField(service, "rolePermissionMapper", permissions);
        ReflectionTestUtils.setField(service, "extRoleMapper", extRoles);
        ReflectionTestUtils.setField(service, "extUserRoleMapper", mock(ExtUserRoleMapper.class));
    }

    @AfterEach
    void clearLogContext() {
        OperationLogContext.clear();
    }

    @Test
    void rejectsPermissionHeldOnlyInAnotherOrganization() {
        operatorRole(role(OPERATOR_ROLE, OTHER_ORG));
        RoleAddRequest request = new RoleAddRequest();
        request.setPermissions(List.of(new PermissionUpdateRequest(SYSTEM_ROLE_READ, true)));

        GenericException denied = assertThrows(GenericException.class, () -> service.add(request, OPERATOR, ORG));

        assertEquals(CrmHttpResultCode.FORBIDDEN, denied.getErrorCode());
        verify(roles, never()).insert(any(Role.class));
    }

    @Test
    void updatesRoleWithExistingPermissionAndNewPermissionWithinGrant() {
        operatorRole(role(OPERATOR_ROLE, ORG));
        Role target = role(TARGET_ROLE, ORG);
        when(extRoles.selectByIdForUpdate(TARGET_ROLE)).thenReturn(target);
        when(roles.selectByPrimaryKey(TARGET_ROLE)).thenReturn(target);
        when(permissions.select(any(RolePermission.class))).thenReturn(List.of(permission(SYSTEM_ROLE_UPDATE)));
        when(permissions.selectListByLambda(any())).thenReturn(List.of(permission(SYSTEM_ROLE_READ)));
        doReturn(new RoleGetResponse()).when(service).get(TARGET_ROLE);
        RoleUpdateRequest request = new RoleUpdateRequest();
        request.setId(TARGET_ROLE);
        request.setPermissions(List.of(
                new PermissionUpdateRequest(SYSTEM_ROLE_UPDATE, true),
                new PermissionUpdateRequest(SYSTEM_ROLE_READ, true)));

        try (var ids = mockStatic(IDGenerator.class)) {
            ids.when(IDGenerator::nextStr).thenReturn("permission-1", "permission-2");
            assertDoesNotThrow(() -> service.update(request, OPERATOR, ORG));
        }

        verify(roles).update(any(Role.class));
    }

    @Test
    void rejectsRoleUpdateWithPermissionOutsideGrantBeforeWriting() {
        when(extRoles.selectByIdForUpdate(TARGET_ROLE)).thenReturn(role(TARGET_ROLE, ORG));
        RoleUpdateRequest request = new RoleUpdateRequest();
        request.setId(TARGET_ROLE);
        request.setPermissions(List.of(new PermissionUpdateRequest(SYSTEM_ROLE_UPDATE, true)));

        GenericException denied = assertThrows(GenericException.class, () -> service.update(request, OPERATOR, ORG));

        assertEquals(CrmHttpResultCode.FORBIDDEN, denied.getErrorCode());
        verify(roles, never()).update(any(Role.class));
    }

    @Test
    void assignmentChecksTargetOrganizationAndPreservesAdministratorAccess() {
        String orgAdmin = InternalRole.ORG_ADMIN.getValue();
        String admin = InternalUser.ADMIN.getValue();
        when(roles.selectByIds(new String[]{orgAdmin})).thenReturn(List.of(role(orgAdmin, ORG)));

        assertEquals(CrmHttpResultCode.FORBIDDEN, assertThrows(GenericException.class,
                () -> service.checkRoleAssignment(List.of(orgAdmin), OPERATOR, ORG)).getErrorCode());
        assertEquals(CrmHttpResultCode.FORBIDDEN, assertThrows(GenericException.class,
                () -> service.checkRoleAssignment(List.of(orgAdmin), admin, OTHER_ORG)).getErrorCode());
        assertDoesNotThrow(() -> service.checkRoleAssignment(List.of(orgAdmin), admin, ORG));

        operatorRole(role(orgAdmin, ORG));
        when(permissions.selectListByLambda(any())).thenReturn(List.of(permission(SYSTEM_ROLE_READ)));
        assertDoesNotThrow(() -> service.checkRoleAssignment(List.of(orgAdmin), OPERATOR, ORG));
    }

    private void operatorRole(Role role) {
        UserRole userRole = new UserRole();
        userRole.setRoleId(role.getId());
        when(userRoles.select(any(UserRole.class))).thenReturn(List.of(userRole));
        when(roles.selectByIds(new String[]{role.getId()})).thenReturn(List.of(role));
    }

    private Role role(String id, String orgId) {
        Role role = new Role();
        role.setId(id);
        role.setOrganizationId(orgId);
        role.setInternal(InternalRole.ORG_ADMIN.getValue().equals(id));
        return role;
    }

    private RolePermission permission(String id) {
        RolePermission permission = new RolePermission();
        permission.setPermissionId(id);
        return permission;
    }
}
