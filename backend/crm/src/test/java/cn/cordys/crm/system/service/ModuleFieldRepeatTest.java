package cn.cordys.crm.system.service;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.mapper.CommonMapper;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.form.domain.CustomForm;
import cn.cordys.crm.system.domain.ModuleField;
import cn.cordys.crm.system.domain.ModuleForm;
import cn.cordys.crm.system.dto.request.FieldRepeatCheckRequest;
import cn.cordys.crm.system.dto.response.FieldRepeatCheckResponse;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ModuleFieldRepeatTest {
    private final ModuleFieldService service = new ModuleFieldService();
    private final CommonMapper common = mock(CommonMapper.class);
    private final FieldRepeatCheckRequest request = new FieldRepeatCheckRequest();
    private BaseMapper<ModuleField> fields;
    private BaseMapper<ModuleForm> forms;
    private BaseMapper<CustomForm> customForms;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        fields = mock(BaseMapper.class);
        forms = mock(BaseMapper.class);
        customForms = mock(BaseMapper.class);
        ReflectionTestUtils.setField(service, "moduleFieldMapper", fields);
        ReflectionTestUtils.setField(service, "moduleFormMapper", forms);
        ReflectionTestUtils.setField(service, "customFormMapper", customForms);
        ReflectionTestUtils.setField(service, "commonMapper", common);
        request.setId("field");
        request.setValue("字段值");
    }

    @ParameterizedTest
    @CsvSource({"customer,customer,customer", "cluePool,clue,clue", "customerOrder,order,sales_order",
            "recordClue,record,follow_up_record", "planBusiness,plan,follow_up_plan"})
    void lookupUsesOwningFormAndDistinguishesUnnamedMatchFromNoMatch(String key, String formKey, String table) {
        bindField(formKey, "org");
        request.setFormKey(key);
        when(common.checkFieldRepeatName(table, table + "_field", "field", "字段值", "org"))
                .thenReturn("").thenReturn(null);
        assertTrue(service.checkRepeat(request, "org").isRepeat());
        assertFalse(service.checkRepeat(request, "org").isRepeat());
    }

    @Test
    void phoneMatchReturnsContactNameInsteadOfComparingNameWithPhone() {
        ModuleField field = bindField("contact", "org");
        field.setType("PHONE");
        field.setInternalKey("contactPhone");
        request.setFormKey("customerContact");
        request.setValue("123 456");
        when(common.checkInternalRepeatName("customer_contact", "phone", "123456", "org")).thenReturn("张三");
        FieldRepeatCheckResponse response = service.checkRepeat(request, "org");
        assertTrue(response.isRepeat());
        assertEquals("张三", response.getName());
    }

    @ParameterizedTest
    @ValueSource(strings = {"customForm", "123"})
    void customFormAcceptsLegacyKeyOrActualId(String key) {
        bindField("123", "org");
        CustomForm custom = new CustomForm();
        custom.setOrganizationId("org");
        when(customForms.selectByPrimaryKey("123")).thenReturn(custom);
        request.setFormKey(key);
        when(common.checkFieldRepeatName("custom_form_data", "custom_form_data_field", "field", "字段值", "org"))
                .thenReturn("记录名称");
        assertTrue(service.checkRepeat(request, "org").isRepeat());
    }

    @ParameterizedTest
    @CsvSource({"customer,org,unknown", "customer,org,contact", "customer,org,customerContact",
            "customer,org,customForm", "customer,other,customer", "123,org,456", "123,org,123"})
    void rejectUnknownMismatchedOrForeignForm(String formKey, String orgId, String requestedKey) {
        bindField(formKey, orgId);
        request.setFormKey(requestedKey);
        assertInvalid("formKey", "module.form.illegal");
    }

    @Test
    void legacyKeyRequiresCustomFormInCurrentOrganization() {
        bindField("123", "org");
        CustomForm custom = new CustomForm();
        custom.setOrganizationId("other");
        when(customForms.selectByPrimaryKey("123")).thenReturn(custom);
        request.setFormKey("customForm");
        assertInvalid("formKey", "module.form.illegal");
    }

    @Test
    void rejectMissingField() {
        request.setFormKey("customer");
        assertInvalid("id", "module.field.not_exist");
    }

    private ModuleField bindField(String formKey, String orgId) {
        ModuleField field = ModuleField.builder().formId("form").type("INPUT").build();
        when(fields.selectByPrimaryKey("field")).thenReturn(field);
        when(forms.selectByPrimaryKey("form")).thenReturn(ModuleForm.builder()
                .formKey(formKey).organizationId(orgId).build());
        return field;
    }

    private void assertInvalid(String parameter, String message) {
        try (var translations = mockStatic(Translator.class)) {
            translations.when(() -> Translator.get(message)).thenReturn(message);
            GenericException error = assertThrows(GenericException.class, () -> service.checkRepeat(request, "org"));
            assertEquals(CrmHttpResultCode.VALIDATE_FAILED, error.getErrorCode());
            assertEquals(Map.of(parameter, message), error.getMessageDetail());
            verifyNoInteractions(common);
        }
    }
}
