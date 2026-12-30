package cn.cordys.crm.system.controller;

import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.crm.system.dto.response.ApiKeyUsageResponse;
import cn.cordys.crm.system.service.ApiKeyUsageService;
import cn.cordys.security.SessionConstants;
import cn.cordys.security.SessionUser;
import org.apache.shiro.authz.annotation.RequiresPermissions;
import org.apache.shiro.mgt.DefaultSecurityManager;
import org.apache.shiro.session.mgt.SimpleSession;
import org.apache.shiro.subject.Subject;
import org.apache.shiro.util.ThreadContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class ApiKeyUsageControllerTest {

    private final ApiKeyUsageService service = mock(ApiKeyUsageService.class);
    private final ApiKeyUsageController controller = new ApiKeyUsageController(service);

    @AfterEach
    void clearSubject() {
        ThreadContext.unbindSubject();
    }

    @Test
    void adminCanQueryAndReceivesTheServiceResponse() {
        bindUser("admin");
        LocalDate startDate = LocalDate.of(2026, 10, 1);
        LocalDate endDate = LocalDate.of(2026, 10, 19);

        ApiKeyUsageResponse response = new ApiKeyUsageResponse();
        when(service.query(startDate, endDate, "user-1")).thenReturn(response);

        assertSame(response, controller.query(startDate, endDate, "user-1"));
        verify(service).query(startDate, endDate, "user-1");
        verifyNoMoreInteractions(service);
    }

    @Test
    void nonAdminCannotReadGlobalStatistics() {
        bindUser("user-1");

        GenericException error = assertThrows(GenericException.class, () -> controller.query(null, null, null));

        assertSame(CrmHttpResultCode.FORBIDDEN, error.getErrorCode());
        verifyNoInteractions(service);
    }

    @Test
    void unauthenticatedUserCannotReadGlobalStatistics() {
        bindUser(null);

        GenericException error = assertThrows(GenericException.class, () -> controller.query(null, null, null));

        assertSame(CrmHttpResultCode.FORBIDDEN, error.getErrorCode());
        verifyNoInteractions(service);
    }

    @Test
    void queryAlsoRequiresOperationLogReadPermission() throws NoSuchMethodException {
        RequiresPermissions permission = ApiKeyUsageController.class
                .getMethod("query", LocalDate.class, LocalDate.class, String.class)
                .getAnnotation(RequiresPermissions.class);

        assertArrayEquals(new String[]{PermissionConstants.OPERATION_LOG_READ}, permission.value());
    }

    @Test
    void adminCanQueryAllWithoutParameters() {
        bindUser("admin");

        ApiKeyUsageResponse response = new ApiKeyUsageResponse();
        when(service.queryAll()).thenReturn(response);

        assertSame(response, controller.queryAll());
        verify(service).queryAll();
        verifyNoMoreInteractions(service);
    }

    @Test
    void nonAdminCannotReadAllStatistics() {
        bindUser("user-1");

        GenericException error = assertThrows(GenericException.class, controller::queryAll);

        assertSame(CrmHttpResultCode.FORBIDDEN, error.getErrorCode());
        verifyNoInteractions(service);
    }

    @Test
    void unauthenticatedUserCannotReadAllStatistics() {
        bindUser(null);

        GenericException error = assertThrows(GenericException.class, controller::queryAll);

        assertSame(CrmHttpResultCode.FORBIDDEN, error.getErrorCode());
        verifyNoInteractions(service);
    }

    @Test
    void queryAllAlsoRequiresOperationLogReadPermission() throws NoSuchMethodException {
        RequiresPermissions permission = ApiKeyUsageController.class.getMethod("queryAll")
                .getAnnotation(RequiresPermissions.class);

        assertArrayEquals(new String[]{PermissionConstants.OPERATION_LOG_READ}, permission.value());
    }

    private void bindUser(String userId) {
        SimpleSession session = new SimpleSession();
        if (userId != null) {
            SessionUser user = new SessionUser();
            user.setId(userId);
            session.setAttribute(SessionConstants.ATTR_USER, user);
        }
        ThreadContext.bind(new Subject.Builder(new DefaultSecurityManager())
                .session(session).authenticated(userId != null).buildSubject());
    }
}
