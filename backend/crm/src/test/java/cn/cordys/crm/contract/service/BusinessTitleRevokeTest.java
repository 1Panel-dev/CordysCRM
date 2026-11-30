package cn.cordys.crm.contract.service;

import cn.cordys.aspectj.dto.LogDTO;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.contract.constants.ContractApprovalStatus;
import cn.cordys.crm.contract.controller.BusinessTitleController;
import cn.cordys.crm.contract.domain.BusinessTitle;
import cn.cordys.crm.contract.dto.request.BusinessTitleApprovalRequest;
import cn.cordys.crm.contract.dto.request.BusinessTitleUpdateRequest;
import cn.cordys.crm.contract.mapper.ExtBusinessTitleMapper;
import cn.cordys.crm.system.service.LogService;
import cn.cordys.mybatis.BaseMapper;
import org.apache.shiro.authz.annotation.RequiresPermissions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BusinessTitleRevokeTest {

    @InjectMocks
    private BusinessTitleService service;
    @Mock
    private BaseMapper<BusinessTitle> businessTitleMapper;
    @Mock
    private ExtBusinessTitleMapper extBusinessTitleMapper;
    @Mock
    private LogService logService;

    private BusinessTitle title;

    @BeforeEach
    void setUp() {
        title = new BusinessTitle();
        title.setId("title");
        title.setOrganizationId("organization");
        title.setCreateUser("creator");
        title.setUpdateUser("editor");
        title.setUpdateTime(1L);
        title.setApprovalStatus(ContractApprovalStatus.APPROVING.name());
    }

    @Test
    void endpointRequiresBusinessTitleUpdatePermission() throws NoSuchMethodException {
        RequiresPermissions permissions = BusinessTitleController.class.getMethod("revoke", String.class)
                .getAnnotation(RequiresPermissions.class);

        assertNotNull(permissions);
        assertArrayEquals(new String[]{PermissionConstants.CONTRACT_BUSINESS_TITLE_UPDATE}, permissions.value());
    }

    @Test
    void organizationAndCreatorMustMatch() {
        when(businessTitleMapper.selectByPrimaryKey("title")).thenReturn(title);

        assertEquals(CrmHttpResultCode.NOT_FOUND, assertThrows(GenericException.class,
                () -> service.revoke("title", "creator", "other-organization")).getErrorCode());
        assertEquals(CrmHttpResultCode.FORBIDDEN, assertThrows(GenericException.class,
                () -> service.revoke("title", "editor", "organization")).getErrorCode());
        verify(businessTitleMapper, never()).update(any());
        verifyNoInteractions(extBusinessTitleMapper, logService);
    }

    @Test
    void editDeleteAndApprovalRequireCurrentOrganization() {
        when(businessTitleMapper.selectByPrimaryKey("title")).thenReturn(title);
        BusinessTitleUpdateRequest update = new BusinessTitleUpdateRequest();
        update.setId("title");
        BusinessTitleApprovalRequest approval = new BusinessTitleApprovalRequest();
        approval.setId("title");

        assertEquals(CrmHttpResultCode.NOT_FOUND, assertThrows(GenericException.class,
                () -> service.update(update, "creator", "other-organization")).getErrorCode());
        assertEquals(CrmHttpResultCode.NOT_FOUND, assertThrows(GenericException.class,
                () -> service.delete("title", "other-organization")).getErrorCode());
        assertEquals(CrmHttpResultCode.NOT_FOUND, assertThrows(GenericException.class,
                () -> service.approvalContract(approval, "creator", "other-organization")).getErrorCode());
        verify(businessTitleMapper, never()).update(any());
        verify(businessTitleMapper, never()).deleteByPrimaryKey(any());
        verifyNoInteractions(extBusinessTitleMapper, logService);
    }

    @ParameterizedTest
    @EnumSource(value = ContractApprovalStatus.class, names = "APPROVING", mode = EnumSource.Mode.EXCLUDE)
    void onlyPendingApprovalCanBeRevoked(ContractApprovalStatus state) {
        title.setApprovalStatus(state.name());
        when(businessTitleMapper.selectByPrimaryKey("title")).thenReturn(title);

        try (MockedStatic<Translator> ignored = mockStatic(Translator.class)) {
            assertThrows(GenericException.class, () -> service.revoke("title", "creator", "organization"));
        }
        verify(businessTitleMapper, never()).update(any());
        verifyNoInteractions(extBusinessTitleMapper, logService);
    }

    @Test
    void logsOnlyWhenConditionalTransitionSucceeds() {
        when(businessTitleMapper.selectByPrimaryKey("title")).thenReturn(title);
        when(extBusinessTitleMapper.revokeApprovingTitle(eq(title), eq("REVOKED"), anyLong())).thenReturn(0, 1);

        try (MockedStatic<Translator> ignored = mockStatic(Translator.class)) {
            assertThrows(GenericException.class, () -> service.revoke("title", "creator", "organization"));
            verifyNoInteractions(logService);

            assertEquals("REVOKED", service.revoke("title", "creator", "organization"));
        }
        verify(logService).add(any(LogDTO.class));
    }
}
