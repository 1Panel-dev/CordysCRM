package cn.cordys.crm.form.service;

import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.constants.InternalUserView;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.dto.BaseTreeNode;
import cn.cordys.common.dto.UserDeptDTO;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.permission.PermissionUtils;
import cn.cordys.common.permission.RelatedResourcePermissionService;
import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.service.BaseService;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.approval.service.ApprovalFlowService;
import cn.cordys.crm.approval.service.ApprovalTodoService;
import cn.cordys.crm.form.domain.CustomForm;
import cn.cordys.crm.form.domain.CustomFormData;
import cn.cordys.crm.form.domain.CustomFormRoleKey;
import cn.cordys.crm.form.dto.request.CustomFormDataBatchUpdateRequest;
import cn.cordys.crm.form.dto.request.CustomFormDataPageRequest;
import cn.cordys.crm.form.dto.request.CustomFormDataUpdateRequest;
import cn.cordys.crm.form.dto.response.CustomFormDataGetResponse;
import cn.cordys.crm.form.dto.response.CustomFormDataListResponse;
import cn.cordys.crm.form.mapper.ExtCustomFormDataMapper;
import cn.cordys.crm.system.dto.field.InputField;
import cn.cordys.crm.system.dto.field.SerialNumberField;
import cn.cordys.crm.system.dto.field.TextAreaField;
import cn.cordys.crm.system.dto.field.base.SubField;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.crm.system.service.ModuleFormService;
import cn.cordys.crm.system.service.DepartmentService;
import cn.cordys.mybatis.BaseMapper;
import com.github.pagehelper.PageHelper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.MockMakers;
import org.springframework.context.MessageSource;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

class CustomFormDataServiceTest {

    @ParameterizedTest
    @CsvSource({
            "MANAGE_OWN, true, false, true, false",
            "MANAGE_ALL, true, false, true, true",
            "VIEW_ALL, true, false, false, false",
            "MANAGE_ALL, false, false, false, false",
            "MANAGE_ALL, true, true, false, false"
    })
    void relatedPageKeepsRecordManagementPermissionIndependentOfReadScope(CustomFormRoleKey scope,
            boolean hasModulePermission, boolean noFormRole, boolean canManageOwn, boolean canManageOther) {
        CustomFormDataService service = spy(serviceWithPermission(scope));
        ResourcePermissionService permissions = mock(ResourcePermissionService.class);
        if (!hasModulePermission) {
            doThrow(new GenericException(CrmHttpResultCode.FORBIDDEN)).when(permissions)
                    .checkPermission(PermissionConstants.CUSTOM_FORM_READ);
        }
        if (noFormRole) {
            doThrow(new GenericException(CrmHttpResultCode.FORBIDDEN)).when(service)
                    .getManageDataScope("form-1", "owner", "org-1");
        }
        BaseService baseService = mock(BaseService.class);
        ExtCustomFormDataMapper mapper = mock(ExtCustomFormDataMapper.class);
        ReflectionTestUtils.setField(service, "resourcePermissionService", permissions);
        ReflectionTestUtils.setField(service, "customFormService", mock(CustomFormService.class));
        ReflectionTestUtils.setField(service, "extCustomFormDataMapper", mapper);
        ReflectionTestUtils.setField(service, "baseService", baseService);
        ReflectionTestUtils.setField(service, "moduleFormMapper", mock(BaseMapper.class));
        ReflectionTestUtils.setField(service, "customFormDataFieldService", mock(CustomFormDataFieldService.class));
        ReflectionTestUtils.setField(service, "moduleFormService", mock(ModuleFormService.class));

        CustomFormDataListResponse own = new CustomFormDataListResponse();
        own.setId("record-1");
        own.setOwner("owner");
        CustomFormDataListResponse other = new CustomFormDataListResponse();
        other.setId("record-2");
        other.setOwner("other");
        var rows = List.of(own, other);
        CustomFormDataPageRequest request = new CustomFormDataPageRequest();
        request.setCustomFormId("form-1");
        request.setCurrent(1);
        request.setPageSize(10);
        when(mapper.list(request, "org-1", "owner", false, null)).thenReturn(rows);
        when(baseService.setCreateUpdateOwnerUserName(rows)).thenReturn(rows);

        try {
            var result = service.page(request, "owner", "org-1", false, true).getList();

            assertEquals(List.of(canManageOwn, canManageOther),
                    result.stream().map(CustomFormDataListResponse::getIsAdmin).toList());
        } finally {
            PageHelper.clearPage();
        }
    }

    @ParameterizedTest
    @EnumSource(CustomFormRoleKey.class)
    @SuppressWarnings("unchecked")
    void lightweightViewPermissionKeepsCustomFormRoleOwnerAndOrganizationRules(CustomFormRoleKey scope) {
        CustomFormDataService service = serviceWithPermission(scope);
        BaseMapper<CustomFormData> mapper = mock(BaseMapper.class);
        ReflectionTestUtils.setField(service, "customFormDataMapper", mapper);
        when(mapper.selectByPrimaryKey("record-1")).thenReturn(record("record-1", "form-1", "org-1", "owner"));

        assertTrue(service.hasViewPermission("record-1", "owner", "org-1"));
        assertEquals(scope != CustomFormRoleKey.MANAGE_OWN, service.hasViewPermission("record-1", "reader", "org-1"));
        assertFalse(service.hasViewPermission("record-1", "owner", "org-2"));
        assertFalse(service.hasViewPermission("missing", "owner", "org-1"));
    }

    @ParameterizedTest
    @EnumSource(CustomFormRoleKey.class)
    @SuppressWarnings("unchecked")
    void changeLogRequiresModuleAndRecordAccessOnMatchingForm(CustomFormRoleKey scope) {
        CustomFormDataService service = serviceWithPermission(scope);
        BaseMapper<CustomFormData> mapper = mock(BaseMapper.class);
        ReflectionTestUtils.setField(service, "customFormDataMapper", mapper);
        ReflectionTestUtils.setField(service, "resourcePermissionService", new ResourcePermissionService());
        when(mapper.selectByPrimaryKey("record-1")).thenReturn(record("record-1", "form-1", "org-1", "owner"));
        Runnable owner = () -> service.checkChangeLogPermission("form-1", "record-1", "owner", "org-1");
        Runnable reader = () -> service.checkChangeLogPermission("form-1", "record-1", "reader", "org-1");

        try (var roles = mockStatic(PermissionUtils.class, withSettings().mockMaker(MockMakers.INLINE))) {
            assertThrows(GenericException.class, owner::run);
            roles.when(() -> PermissionUtils.hasPermission(PermissionConstants.CUSTOM_FORM_READ)).thenReturn(true);
            assertDoesNotThrow(owner::run);
            if (scope == CustomFormRoleKey.MANAGE_OWN) {
                assertThrows(GenericException.class, reader::run);
            } else {
                assertDoesNotThrow(reader::run);
            }
            assertThrows(GenericException.class,
                    () -> service.checkChangeLogPermission("form-2", "record-1", "owner", "org-1"));
            assertThrows(GenericException.class,
                    () -> service.checkChangeLogPermission("form-1", "record-1", "owner", "org-2"));
            assertThrows(GenericException.class,
                    () -> service.checkChangeLogPermission("form-1", "missing", "owner", "org-1"));
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void lightweightViewPermissionOnlyConvertsExpectedAccessFailuresToFalse() {
        CustomFormDataService service = org.mockito.Mockito.spy(serviceWithManageAllPermission());
        BaseMapper<CustomFormData> mapper = mock(BaseMapper.class);
        ReflectionTestUtils.setField(service, "customFormDataMapper", mapper);
        when(mapper.selectByPrimaryKey("record-1")).thenReturn(record("record-1", "form-1", "org-1", "owner"));
        for (CrmHttpResultCode code : List.of(CrmHttpResultCode.FORBIDDEN, CrmHttpResultCode.NOT_FOUND)) {
            org.mockito.Mockito.doThrow(new GenericException(code)).when(service).getDataScope("form-1", "reader",
                    "org-1");
            assertFalse(service.hasViewPermission("record-1", "reader", "org-1"));
        }
        GenericException unexpected = new GenericException("非权限业务异常");
        org.mockito.Mockito.doThrow(unexpected).when(service).getDataScope("form-1", "reader", "org-1");
        assertSame(unexpected,
                assertThrows(GenericException.class, () -> service.hasViewPermission("record-1", "reader", "org-1")));
    }

    @ParameterizedTest
    @EnumSource(CustomFormRoleKey.class)
    @SuppressWarnings("unchecked")
    void 客户关联隔离仍保留表单角色可读范围(CustomFormRoleKey scope) {
        CustomFormDataService service = serviceWithPermission(scope);
        BaseMapper<CustomFormData> mapper = mock(BaseMapper.class);
        RelatedResourcePermissionService relatedPermissions = mock(RelatedResourcePermissionService.class);
        ReflectionTestUtils.setField(service, "customFormDataMapper", mapper);
        ReflectionTestUtils.setField(service, "relatedResourcePermissionService", relatedPermissions);
        when(mapper.selectByPrimaryKey("record-1"))
                .thenReturn(record("record-1", "form-1", "org-1", "collaborator"));
        when(relatedPermissions.isIsolatedData("form-1", "record-1", "reader", "org-1")).thenReturn(true);

        assertEquals(scope != CustomFormRoleKey.MANAGE_OWN, service.hasViewPermission("record-1", "reader", "org-1"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void 协作隔离的关联详情不能仅凭审批授权读取() {
        CustomFormDataService service = serviceWithPermission(CustomFormRoleKey.MANAGE_OWN);
        BaseMapper<CustomFormData> mapper = mock(BaseMapper.class);
        RelatedResourcePermissionService relatedPermissions = mock(RelatedResourcePermissionService.class);
        ResourcePermissionService permissions = mock(ResourcePermissionService.class);
        ReflectionTestUtils.setField(service, "customFormDataMapper", mapper);
        ReflectionTestUtils.setField(service, "relatedResourcePermissionService", relatedPermissions);
        ReflectionTestUtils.setField(service, "resourcePermissionService", permissions);
        when(mapper.selectByPrimaryKey("record-1"))
                .thenReturn(record("record-1", "form-1", "org-1", "collaborator"));
        when(permissions.hasApprovalViewPermission("record-1", "reader", "org-1", "form-1")).thenReturn(true);
        when(relatedPermissions.isIsolatedData("form-1", "record-1", "reader", "org-1")).thenReturn(true);

        assertEquals(CrmHttpResultCode.FORBIDDEN, assertThrows(GenericException.class,
                () -> service.get("record-1", "reader", "org-1")).getErrorCode());
        verify(permissions).checkPermission(PermissionConstants.CUSTOM_FORM_READ);
    }

    @Test
    @SuppressWarnings("unchecked")
    void batchUpdateKeepsOriginalBatchPathWithoutFormulaCalculation() {
        BaseMapper<CustomFormData> mapper = mock(BaseMapper.class);
        ApprovalFlowService approvalFlowService = mock(ApprovalFlowService.class);
        CustomFormDataFieldService fields = mock(CustomFormDataFieldService.class);
        CustomFormDataService service = org.mockito.Mockito.spy(serviceWithManageAllPermission());
        ReflectionTestUtils.setField(service, "customFormDataMapper", mapper);
        ReflectionTestUtils.setField(service, "customFormDataFieldService", fields);
        ReflectionTestUtils.setField(service, "extCustomFormDataMapper",
                mock(cn.cordys.crm.form.mapper.ExtCustomFormDataMapper.class));
        ReflectionTestUtils.setField(service, "approvalFlowService", approvalFlowService);

        CustomFormData first = new CustomFormData();
        first.setId("one");
        first.setCustomFormId("form-1");
        first.setOrganizationId("org-1");
        CustomFormData second = new CustomFormData();
        second.setId("two");
        second.setCustomFormId("form-1");
        second.setOrganizationId("org-1");
        when(mapper.selectByIds(anyList())).thenReturn(List.of(first, second));
        InputField field = new InputField();
        field.setId("note");
        field.setType("INPUT");
        when(fields.getAndCheckField("note", "org-1")).thenReturn(field);
        java.util.List<CustomFormDataUpdateRequest> updates = new java.util.ArrayList<>();
        org.mockito.Mockito.doAnswer(invocation -> {
            updates.add(invocation.getArgument(0));
            return null;
        }).when(service).update(org.mockito.ArgumentMatchers.any(), anyString(), anyString(), eq(true));
        CustomFormDataBatchUpdateRequest request = new CustomFormDataBatchUpdateRequest();
        request.setCustomFormId("form-1");
        request.setIds(List.of("one", "two"));
        request.setFieldId("note");
        request.setFieldValue("new");

        service.batchUpdate(request, "user-1", "org-1");

        assertEquals(List.of(), updates);
    }

    private MessageSource originalMessageSource;

    @BeforeEach
    void initializeTranslator() {
        originalMessageSource = (MessageSource) ReflectionTestUtils.getField(
                Translator.class, "messageSource");
        ReflectionTestUtils.setField(
                Translator.class, "messageSource", new StaticMessageSource());
    }

    @AfterEach
    void restoreTranslator() {
        ReflectionTestUtils.setField(
                Translator.class, "messageSource", originalMessageSource);
    }

    @Test
    @SuppressWarnings("unchecked")
    void updateKeepsReplacementContractAfterOwnerTransferWithoutFormulaCalculation() {
        BaseMapper<CustomFormData> dataMapper = mock(BaseMapper.class);
        CustomFormDataFieldService fieldService = mock(
                CustomFormDataFieldService.class);
        ModuleFormCacheService formCacheService = mock(
                ModuleFormCacheService.class);
        BaseService baseService = mock(BaseService.class);
        CustomFormDataService service = serviceWithPermission(CustomFormRoleKey.MANAGE_OWN);
        ReflectionTestUtils.setField(service, "customFormDataMapper", dataMapper);
        ReflectionTestUtils.setField(
                service, "customFormDataFieldService", fieldService);
        ReflectionTestUtils.setField(
                service, "moduleFormCacheService", formCacheService);
        ReflectionTestUtils.setField(service, "baseService", baseService);

        CustomFormData persisted = new CustomFormData();
        persisted.setId("record-1");
        persisted.setCustomFormId("form-1");
        persisted.setName("原名称");
        persisted.setOwner("user-1");
        persisted.setCreateUser("previous-owner");
        persisted.setOrganizationId("org-1");
        when(dataMapper.selectByPrimaryKey("record-1")).thenReturn(persisted);

        SerialNumberField serial = new SerialNumberField();
        serial.setId("serial-field");
        serial.setType("SERIAL_NUMBER");
        InputField note = new InputField();
        note.setId("note-field");
        note.setType("INPUT");
        TextAreaField description = new TextAreaField();
        description.setId("description-field");
        description.setType("TEXTAREA");
        SubField keptItems = new SubField();
        keptItems.setId("kept-items-field");
        keptItems.setType("SUB_PRODUCT");
        SubField clearedItems = new SubField();
        clearedItems.setId("cleared-items-field");
        clearedItems.setType("SUB_PRODUCT");
        ModuleFormConfigDTO config = new ModuleFormConfigDTO();
        config.setFields(List.of(serial, note, description, keptItems, clearedItems));
        when(formCacheService.getBusinessFormConfig("form-1", "org-1"))
                .thenReturn(config);
        when(fieldService.getModuleFieldValuesByResourceId("record-1"))
                .thenReturn(List.of(
                        new BaseModuleFieldValue("serial-field", "SN-0001"),
                        new BaseModuleFieldValue("note-field", "旧备注"),
                        new BaseModuleFieldValue("description-field", "旧长文本"),
                        new BaseModuleFieldValue("kept-items-field", List.of(Map.of("id", "row-1"))),
                        new BaseModuleFieldValue("cleared-items-field", List.of(Map.of("id", "row-2")))));

        CustomFormDataUpdateRequest request = new CustomFormDataUpdateRequest();
        request.setId("record-1");
        request.setCustomFormId("form-1");
        request.setName("新名称");
        request.setModuleFields(List.of(
                new BaseModuleFieldValue("serial-field", "伪造编号"),
                new BaseModuleFieldValue("note-field", "新备注"),
                new BaseModuleFieldValue("cleared-items-field", List.of())));

        service.update(request, "user-1", "org-1", true);

        assertEquals(3, request.getModuleFields().size());
        assertEquals("新备注", valueOf(request, "note-field"));
        assertEquals("伪造编号", valueOf(request, "serial-field"));
        assertEquals(List.of(), valueOf(request, "cleared-items-field"));
        verify(fieldService).saveModuleField(
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.eq("org-1"),
                org.mockito.ArgumentMatchers.eq("user-1"),
                org.mockito.ArgumentMatchers.eq(request.getModuleFields()),
                org.mockito.ArgumentMatchers.eq(true));
    }

    @Test
    @SuppressWarnings("unchecked")
    void batchUpdateRejectsWhenAnyRequestedRecordIsMissing() {
        BaseMapper<CustomFormData> dataMapper = mock(BaseMapper.class);
        CustomFormDataService service = serviceWithManageAllPermission();
        ReflectionTestUtils.setField(service, "customFormDataMapper", dataMapper);
        CustomFormData existing = new CustomFormData();
        existing.setId("record-1");
        when(dataMapper.selectByIds(anyList())).thenReturn(List.of(existing));

        CustomFormDataBatchUpdateRequest request = new CustomFormDataBatchUpdateRequest();
        request.setCustomFormId("form-1");
        request.setIds(List.of("record-1", "missing-record"));
        request.setFieldId("note-field");
        request.setFieldValue("新备注");

        assertThrows(GenericException.class,
                () -> service.batchUpdate(request, "user-1", "org-1"));
        verify(dataMapper, never()).update(org.mockito.ArgumentMatchers.any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void deleteAllowsManageOwnUserAfterOwnerTransfer() {
        BaseMapper<CustomFormData> dataMapper = mock(BaseMapper.class);
        CustomFormDataFieldService fieldService = mock(CustomFormDataFieldService.class);
        CustomFormDataService service = serviceWithPermission(CustomFormRoleKey.MANAGE_OWN);
        ReflectionTestUtils.setField(service, "customFormDataMapper", dataMapper);
        ReflectionTestUtils.setField(service, "customFormDataFieldService", fieldService);
        ReflectionTestUtils.setField(service, "approvalTodoService", mock(ApprovalTodoService.class));

        CustomFormData transferred = record("record-1", "form-1", "org-1", "owner-2");
        transferred.setCreateUser("owner-1");
        when(dataMapper.selectByPrimaryKey("record-1")).thenReturn(transferred);

        service.delete("record-1", "owner-2", "org-1");

        verify(fieldService).deleteByResourceId("record-1");
        verify(dataMapper).deleteByPrimaryKey("record-1");
    }

    @Test
    @SuppressWarnings("unchecked")
    void getRejectsPreviousCreatorAfterOwnerTransfer() {
        BaseMapper<CustomFormData> dataMapper = mock(BaseMapper.class);
        CustomFormDataService service = serviceWithPermission(CustomFormRoleKey.MANAGE_OWN);
        ReflectionTestUtils.setField(service, "customFormDataMapper", dataMapper);

        ResourcePermissionService resourcePermissionService = mock(ResourcePermissionService.class);
        ReflectionTestUtils.setField(service, "resourcePermissionService", resourcePermissionService);

        CustomFormData transferred = record("record-1", "form-1", "org-1", "owner-2");
        transferred.setCreateUser("owner-1");
        when(dataMapper.selectByPrimaryKey("record-1")).thenReturn(transferred);

        assertThrows(GenericException.class,
                () -> service.get("record-1", "owner-1", "org-1"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void batchUpdateRejectsRecordFromOtherOrganization() {
        BaseMapper<CustomFormData> dataMapper = mock(BaseMapper.class);
        CustomFormDataFieldService fieldService = mock(CustomFormDataFieldService.class);
        CustomFormDataService service = serviceWithManageAllPermission();
        ReflectionTestUtils.setField(service, "customFormDataMapper", dataMapper);
        ReflectionTestUtils.setField(service, "customFormDataFieldService", fieldService);
        when(dataMapper.selectByIds(anyList()))
                .thenReturn(List.of(record("record-1", "form-1", "org-2", "owner-1")));

        CustomFormDataBatchUpdateRequest request = new CustomFormDataBatchUpdateRequest();
        request.setCustomFormId("form-1");
        request.setIds(List.of("record-1"));
        request.setFieldId("note-field");
        request.setFieldValue("新备注");

        assertThrows(GenericException.class,
                () -> service.batchUpdate(request, "user-1", "org-1"));
        verify(fieldService, never()).getAndCheckField(anyString(), anyString());
    }

    @Test
    @SuppressWarnings("unchecked")
    void updateRejectsRecordFromOtherOrganizationBeforeReadingFields() {
        BaseMapper<CustomFormData> dataMapper = mock(BaseMapper.class);
        CustomFormDataFieldService fieldService = mock(CustomFormDataFieldService.class);
        CustomFormDataService service = serviceWithManageAllPermission();
        ReflectionTestUtils.setField(service, "customFormDataMapper", dataMapper);
        ReflectionTestUtils.setField(service, "customFormDataFieldService", fieldService);
        when(dataMapper.selectByPrimaryKey("record-1"))
                .thenReturn(record("record-1", "form-1", "org-2", "owner-1"));

        CustomFormDataUpdateRequest request = new CustomFormDataUpdateRequest();
        request.setId("record-1");
        request.setCustomFormId("form-1");
        request.setName("新名称");

        assertThrows(GenericException.class,
                () -> service.update(request, "user-1", "org-1", true));
        verify(fieldService, never()).getModuleFieldValuesByResourceId(anyString());
    }

    @Test
    @SuppressWarnings("unchecked")
    void updateWithoutModuleFieldsDoesNotReadOrRewriteThemAndReadFailureStopsReplacement() {
        BaseMapper<CustomFormData> dataMapper = mock(BaseMapper.class);
        CustomFormDataFieldService fieldService = mock(CustomFormDataFieldService.class);
        ModuleFormCacheService formCacheService = mock(ModuleFormCacheService.class);
        CustomFormDataService service = serviceWithManageAllPermission();
        ReflectionTestUtils.setField(service, "customFormDataMapper", dataMapper);
        ReflectionTestUtils.setField(service, "customFormDataFieldService", fieldService);
        ReflectionTestUtils.setField(service, "moduleFormCacheService", formCacheService);

        CustomFormData persisted = record("record-1", "form-1", "org-1", "owner-1");
        persisted.setName("原名称");
        when(dataMapper.selectByPrimaryKey("record-1")).thenReturn(persisted);
        ModuleFormConfigDTO config = new ModuleFormConfigDTO();
        config.setFields(List.of());
        when(formCacheService.getBusinessFormConfig("form-1", "org-1"))
                .thenReturn(config);
        when(fieldService.getModuleFieldValuesByResourceId("record-1"))
                .thenThrow(new GenericException("严格读取失败"));
        ReflectionTestUtils.setField(service, "baseService", mock(BaseService.class));

        CustomFormDataUpdateRequest request = new CustomFormDataUpdateRequest();
        request.setId("record-1");
        request.setCustomFormId("form-1");
        request.setName("新名称");

        service.update(request, "user-1", "org-1", true);
        verify(fieldService, never()).getModuleFieldValuesByResourceId(anyString());
        org.junit.jupiter.api.Assertions.assertNull(request.getModuleFields());
        request.setModuleFields(List.of(new BaseModuleFieldValue("note", "新备注")));
        assertThrows(GenericException.class,
                () -> service.update(request, "user-1", "org-1", true));
        verify(fieldService, never()).deleteByResourceId(anyString());
        verify(fieldService, never()).saveModuleField(
                org.mockito.ArgumentMatchers.any(), anyString(), anyString(), anyList(), anyBoolean());
    }

    @Test
    @SuppressWarnings("unchecked")
    void customFormDeleteRejectsOtherOrganizationBeforeAdminCheck() {
        BaseMapper<CustomForm> formMapper = mock(BaseMapper.class);
        ModuleFormCacheService formCacheService = mock(ModuleFormCacheService.class);
        CustomFormService service = new CustomFormService();
        ReflectionTestUtils.setField(service, "customFormMapper", formMapper);
        ReflectionTestUtils.setField(service, "moduleFormCacheService", formCacheService);

        CustomForm form = new CustomForm();
        form.setId("form-1");
        form.setOrganizationId("org-2");
        when(formMapper.selectByPrimaryKey("form-1")).thenReturn(form);

        assertThrows(GenericException.class,
                () -> service.delete("form-1", "user-1", "org-1"));
        verify(formCacheService, never()).delete(anyString(), anyString());
    }

    @ParameterizedTest
    @CsvSource({ "false,false,", "true,false,", "true,true,", "true,false,FORBIDDEN", "false,false,FORBIDDEN",
            "true,false,NOT_FOUND", "true,false,FAILED" })
    @SuppressWarnings("unchecked")
    void getFillsDepartmentAndKeepsApprovalViewAndManagementPermissionSeparate(boolean approvalView, boolean isolated,
            CrmHttpResultCode scopeError) {
        BaseMapper<CustomFormData> dataMapper = mock(BaseMapper.class);
        CustomFormDataFieldService fieldService = mock(CustomFormDataFieldService.class);
        ModuleFormCacheService formCacheService = mock(ModuleFormCacheService.class);
        BaseService baseService = mock(BaseService.class);
        ModuleFormService moduleFormService = mock(ModuleFormService.class);
        CustomFormDataService service = spy(serviceWithManageAllPermission());
        GenericException failure = scopeError == null ? null : new GenericException(scopeError);
        if (failure != null) {
            doThrow(failure).when(service).getManageDataScope("form-1", "owner-1", "org-1");
        }
        ReflectionTestUtils.setField(service, "customFormDataMapper", dataMapper);
        ReflectionTestUtils.setField(service, "customFormDataFieldService", fieldService);
        ReflectionTestUtils.setField(service, "moduleFormCacheService", formCacheService);
        ReflectionTestUtils.setField(service, "baseService", baseService);
        ReflectionTestUtils.setField(service, "moduleFormService", moduleFormService);
        ResourcePermissionService permissions = mock(ResourcePermissionService.class);
        ReflectionTestUtils.setField(service, "resourcePermissionService", permissions);
        when(permissions.hasApprovalViewPermission("record-1", "owner-1", "org-1", "form-1")).thenReturn(approvalView);
        RelatedResourcePermissionService relatedPermissions = mock(RelatedResourcePermissionService.class);
        ReflectionTestUtils.setField(service, "relatedResourcePermissionService", relatedPermissions);
        when(relatedPermissions.isIsolatedData("form-1", "record-1", "owner-1", "org-1")).thenReturn(isolated);

        CustomFormData data = record("record-1", "form-1", "org-1", "owner-1");
        data.setCreateUser("owner-1");
        data.setUpdateUser("owner-1");
        when(dataMapper.selectByPrimaryKey("record-1")).thenReturn(data);
        when(baseService.getUserNameMap(anyList())).thenReturn(Map.of("owner-1", "负责人"));
        when(baseService.getUserDeptMapByUserId("owner-1", "org-1"))
                .thenReturn(new UserDeptDTO("owner-1", "dept-1", "销售部"));
        when(formCacheService.getBusinessFormConfig("form-1", "org-1"))
                .thenReturn(new ModuleFormConfigDTO());
        when(moduleFormService.getOptionMap(any(), anyList()))
                .thenReturn(new HashMap<>());

        if (failure != null && (!approvalView || scopeError != CrmHttpResultCode.FORBIDDEN)) {
            assertSame(failure,
                    assertThrows(GenericException.class, () -> service.get("record-1", "owner-1", "org-1")));
            return;
        }
        CustomFormDataGetResponse response = service.get("record-1", "owner-1", "org-1");

        assertEquals(scopeError == null, response.getIsAdmin());
        assertEquals("dept-1", response.getDepartmentId());
        assertEquals("销售部", response.getDepartmentName());
    }

    @Test
    @SuppressWarnings("unchecked")
    void buildListFillsDepartmentFromOwnerDepartment() {
        CustomFormDataFieldService fieldService = mock(CustomFormDataFieldService.class);
        BaseService baseService = mock(BaseService.class);
        ModuleFormService moduleFormService = mock(ModuleFormService.class);
        CustomFormDataService service = serviceWithManageAllPermission();
        ReflectionTestUtils.setField(service, "customFormDataFieldService", fieldService);
        ReflectionTestUtils.setField(service, "baseService", baseService);
        ReflectionTestUtils.setField(service, "moduleFormService", moduleFormService);
        when(fieldService.setBusinessRefFieldValue(anyList(), anyList(), any()))
                .thenReturn(new HashMap<>());

        CustomFormDataListResponse owned = new CustomFormDataListResponse();
        owned.setId("record-1");
        owned.setOwner("owner-1");
        CustomFormDataListResponse unknownOwner = new CustomFormDataListResponse();
        unknownOwner.setId("record-2");
        unknownOwner.setOwner("owner-2");
        List<CustomFormDataListResponse> list = List.of(owned, unknownOwner);

        when(baseService.getUserDeptMapByUserIds(anyList(), eq("org-1")))
                .thenReturn(Map.of("owner-1", new UserDeptDTO("owner-1", "dept-1", "销售部")));

        service.buildList(list, "form-1", "org-1");

        assertEquals("dept-1", owned.getDepartmentId());
        assertEquals("销售部", owned.getDepartmentName());
        // 查不到部门时保持为空, 不写入占位值
        assertNull(unknownOwner.getDepartmentId());
        assertNull(unknownOwner.getDepartmentName());
    }

    @Test
    @SuppressWarnings("unchecked")
    void systemViewsRespectCustomFormRoleScopeAndDepartmentTree() {
        CustomFormDataService service = serviceWithManageAllPermission();
        BaseMapper<cn.cordys.crm.system.domain.OrganizationUser> organizationUserMapper = mock(BaseMapper.class);
        DepartmentService departmentService = mock(DepartmentService.class);
        ReflectionTestUtils.setField(service, "organizationUserMapper", organizationUserMapper);
        ReflectionTestUtils.setField(service, "departmentService", departmentService);

        cn.cordys.crm.system.domain.OrganizationUser currentUser =
                new cn.cordys.crm.system.domain.OrganizationUser();
        currentUser.setDepartmentId("sales");
        when(organizationUserMapper.selectOne(any())).thenReturn(currentUser);
        BaseTreeNode sales = new BaseTreeNode("sales", "销售部");
        sales.addChild(new BaseTreeNode("east", "华东组"));
        when(departmentService.getTree("org-1")).thenReturn(List.of(sales));

        var allScope = service.resolveViewScope(InternalUserView.ALL.name(), CustomFormRoleKey.MANAGE_ALL,
                "user-1", "org-1");
        assertFalse(allScope.ownerOnly());
        assertNull(allScope.departmentIds());

        var selfScope = service.resolveViewScope(InternalUserView.SELF.name(), CustomFormRoleKey.VIEW_ALL,
                "user-1", "org-1");
        assertTrue(selfScope.ownerOnly());

        var departmentScope = service.resolveViewScope(InternalUserView.DEPARTMENT.name(),
                CustomFormRoleKey.VIEW_ALL, "user-1", "org-1");
        assertEquals(List.of("sales", "east"), departmentScope.departmentIds());

        var ownAllScope = service.resolveViewScope(InternalUserView.ALL.name(), CustomFormRoleKey.MANAGE_OWN,
                "user-1", "org-1");
        assertTrue(ownAllScope.ownerOnly());
    }

    @ParameterizedTest
    @EnumSource(CustomFormRoleKey.class)
    void tabEnableConfigUsesCustomFormRoleScope(CustomFormRoleKey scope) {
        var result = serviceWithPermission(scope).getTabEnableConfig("form-1", "user-1", "org-1");

        assertEquals(scope != CustomFormRoleKey.MANAGE_OWN, result.getAll());
        assertEquals(scope != CustomFormRoleKey.MANAGE_OWN, result.getDept());
    }

    private Object valueOf(
            CustomFormDataUpdateRequest request, String fieldId) {
        return request.getModuleFields().stream()
                .filter(value -> fieldId.equals(value.getFieldId()))
                .findFirst()
                .orElseThrow()
                .getFieldValue();
    }

    private CustomFormDataService serviceWithManageAllPermission() {
        return serviceWithPermission(CustomFormRoleKey.MANAGE_ALL);
    }

    private CustomFormData record(String id, String formId, String orgId, String owner) {
        CustomFormData data = new CustomFormData();
        data.setId(id);
        data.setCustomFormId(formId);
        data.setOrganizationId(orgId);
        data.setOwner(owner);
        return data;
    }

    private CustomFormDataService serviceWithPermission(CustomFormRoleKey permission) {
        CustomFormDataService service = new CustomFormDataService() {
            @Override
            CustomFormRoleKey getManageDataScope(String formId, String userId, String orgId) {
                return permission;
            }

            @Override
            CustomFormRoleKey getDataScope(String formId, String userId, String orgId) {
                return permission;
            }
        };
        ReflectionTestUtils.setField(service, "relatedResourcePermissionService",
                mock(RelatedResourcePermissionService.class));
        return service;
    }
}
