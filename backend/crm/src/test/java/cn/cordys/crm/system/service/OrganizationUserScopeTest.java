package cn.cordys.crm.system.service;

import cn.cordys.common.exception.GenericException;
import cn.cordys.crm.system.domain.User;
import cn.cordys.crm.system.dto.request.UserBatchRequest;
import cn.cordys.crm.system.dto.response.UserResponse;
import cn.cordys.crm.system.mapper.ExtOrganizationUserMapper;
import cn.cordys.crm.system.mapper.ExtUserMapper;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrganizationUserScopeTest {
    private final OrganizationUserService service = new OrganizationUserService();

    @Mock
    private ExtOrganizationUserMapper members;
    @Mock
    private ExtUserMapper users;
    @Mock
    private BaseMapper<User> accounts;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "extOrganizationUserMapper", members);
        ReflectionTestUtils.setField(service, "extUserMapper", users);
        ReflectionTestUtils.setField(service, "userMapper", accounts);
    }

    @Test
    void detailChecksOrganizationBeforeLoadingSupervisorAndRoles() {
        UserResponse member = new UserResponse();
        member.setOrganizationId("other");
        member.setSupervisorId("supervisor");
        when(users.getUserDetail("member")).thenReturn(member);

        assertThrows(GenericException.class, () -> service.getUserDetail("member", "org"));
        verifyNoInteractions(accounts);
    }

    @Test
    void detailStillLoadsRolesForCurrentOrganization() {
        UserResponse member = new UserResponse();
        member.setUserId("user");
        member.setOrganizationId("org");
        when(users.getUserDetail("member")).thenReturn(member);

        assertSame(member, service.getUserDetail("member", "org"));
        verify(users).getUserRole(List.of("user"), "org");
    }

    @Test
    void resetRejectsNonMemberBeforeReadingGlobalAccount() {
        assertThrows(GenericException.class, () -> service.resetPassword("outside", "operator", "org"));
        verify(members).getOrgUserIdByUserId("org", "outside");
        verifyNoInteractions(accounts);
    }

    @Test
    void mixedBatchDoesNotLoadOrChangePasswords() {
        UserBatchRequest request = new UserBatchRequest();
        request.setIds(List.of("inside", "outside"));
        when(members.countMembers(request.getIds(), "org")).thenReturn(1);

        assertThrows(GenericException.class, () -> service.batchResetPassword(request, "operator", "org"));
        verify(members, never()).getUserList(request, "org");
        verifyNoInteractions(accounts, users);
    }

    @Test
    void emptyBatchNeverQueriesMembers() {
        assertThrows(GenericException.class,
                () -> service.batchResetPassword(new UserBatchRequest(), "operator", "org"));
        verifyNoInteractions(members, accounts, users);
    }
}
