package cn.cordys.crm.system.service;

import static cn.cordys.common.constants.PermissionConstants.SYSTEM_ROLE_READ;
import static cn.cordys.common.constants.PermissionConstants.SYSTEM_ROLE_UPDATE;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.common.constants.InternalRole;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.crm.system.domain.Role;
import cn.cordys.crm.system.domain.RolePermission;
import cn.cordys.crm.system.domain.UserRole;
import cn.cordys.crm.system.dto.request.PermissionUpdateRequest;
import cn.cordys.crm.system.dto.request.RoleUpdateRequest;
import cn.cordys.crm.system.dto.response.RoleGetResponse;
import cn.cordys.crm.system.mapper.ExtRoleMapper;
import cn.cordys.crm.system.mapper.ExtUserRoleMapper;
import cn.cordys.mybatis.BaseMapper;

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
