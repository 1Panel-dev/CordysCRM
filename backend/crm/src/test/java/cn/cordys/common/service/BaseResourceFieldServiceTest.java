package cn.cordys.common.service;

import cn.cordys.common.constants.FormKey;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.mapper.CommonMapper;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.uid.SerialNumGenerator;
import cn.cordys.common.uid.impl.DefaultUidGenerator;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.common.util.JSON;
import cn.cordys.common.util.Translator;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.base.TestUidGenerators;
import cn.cordys.crm.contract.service.ContractPaymentPlanFieldService;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.customer.domain.CustomerContact;
import cn.cordys.crm.customer.domain.CustomerContactField;
import cn.cordys.crm.customer.domain.CustomerField;
import cn.cordys.crm.customer.service.CustomerContactFieldService;
import cn.cordys.crm.customer.service.CustomerFieldService;
import cn.cordys.crm.form.domain.CustomFormData;
import cn.cordys.crm.form.domain.CustomFormDataField;
import cn.cordys.crm.form.domain.CustomFormDataFieldBlob;
import cn.cordys.crm.form.service.CustomFormDataFieldService;
import cn.cordys.crm.system.dto.field.AttachmentField;
import cn.cordys.crm.system.dto.field.InputField;
import cn.cordys.crm.system.dto.field.InputNumberField;
import cn.cordys.crm.system.dto.field.PhoneField;
import cn.cordys.crm.system.dto.field.PictureField;
import cn.cordys.crm.system.dto.field.ProductSubField;
import cn.cordys.crm.system.dto.field.RichTextField;
import cn.cordys.crm.system.dto.field.SerialNumberField;
import cn.cordys.crm.system.dto.field.TextAreaField;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.dto.field.base.RuleProp;
import cn.cordys.crm.system.dto.request.ResourceBatchEditRequest;
import cn.cordys.crm.system.dto.request.UploadTransferRequest;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.service.AttachmentService;
import cn.cordys.crm.system.mapper.ExtRichTextImageMapper;
import cn.cordys.crm.system.service.ModuleFormService;
import cn.cordys.crm.system.service.RichTextImageService;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationContext;
import org.springframework.context.MessageSource;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class BaseResourceFieldServiceTest {
    private ApplicationContext previousContext;
    private MessageSource previousMessageSource;

    @BeforeEach
    void saveContext() {
        previousContext = (ApplicationContext) ReflectionTestUtils.getField(CommonBeanFactory.class, "context");
        previousMessageSource = (MessageSource) ReflectionTestUtils.getField(Translator.class, "messageSource");
        new Translator().setMessageSource(new StaticMessageSource());
    }

    @AfterEach
    void cleanContext() {
        CustomFormDataFieldService.clearFormKey();
        OrganizationContext.clear();
        new CommonBeanFactory().setApplicationContext(previousContext);
        new Translator().setMessageSource(previousMessageSource);
    }

    @ParameterizedTest
    @ValueSource(strings = { "SUB_PRODUCT", "SUB_PRICE", "SERIAL_NUMBER", "FORMULA", "STATISTIC", "ATTACHMENT",
            "PICTURE", "DIVIDER" })
    void batchUpdateRejectsUnsupportedFieldTypes(String type) {
        InputField field = new InputField();
        field.setType(type);
        assertThrows(GenericException.class, () -> checkBatchField(field, "新值"));
    }

    @ParameterizedTest
    @ValueSource(strings = { "system", "readonly", "child", "reference" })
    void batchUpdateRejectsDisplayAndSubtableChildFields(String scope) {
        InputField field = new InputField();
        field.setType("INPUT");
        switch (scope) {
        case "system" -> field.setSys(true);
        case "readonly" -> field.setEditable(false);
        case "child" -> field.setSubTableFieldId("subtable");
        case "reference" -> field.setResourceFieldId("source");
        }
        assertThrows(GenericException.class, () -> checkBatchField(field, "新值"));
    }

    @Test
    void batchUpdateRejectsSubtableChildWithoutParentMarker() {
        InputField child = new InputField();
        child.setType("INPUT");
        ProductSubField subtable = new ProductSubField();
        subtable.setId("subtable");
        subtable.setType("SUB_PRODUCT");
        subtable.setSubFields(List.of(child));
        assertThrows(GenericException.class, () -> checkBatchField(child, "新值", List.of(subtable)));
        assertEquals(child, new ContractPaymentPlanFieldService().getAndCheckField("field-1", "org-1"));
    }

    @Test
    void batchUpdateValidatesRequiredAndNumberValuesAndResolvesBusinessKey() {
        InputField name = new InputField();
        name.setType("INPUT");
        name.setInternalKey("contractPaymentPlanName");
        name.setRules(List.of(new RuleProp("required")));
        assertThrows(GenericException.class, () -> checkBatchField(name, " "));
        assertEquals("name", checkBatchField(name, "新名称").getBusinessKey());

        InputNumberField amount = new InputNumberField();
        amount.setType("INPUT_NUMBER");
        assertThrows(GenericException.class, () -> checkBatchField(amount, "无效金额"));
        assertEquals(amount, checkBatchField(amount, 100));

        TextAreaField note = new TextAreaField();
        note.setType("TEXTAREA");
        assertEquals(note, checkBatchField(note, null));
    }

    private BaseField checkBatchField(BaseField field, Object value) {
        return checkBatchField(field, value, List.of(field));
    }

    private BaseField checkBatchField(BaseField field, Object value, List<BaseField> topLevelFields) {
        ModuleFormService forms = mock(ModuleFormService.class);
        ApplicationContext context = mock(ApplicationContext.class);
        when(context.getBean(ModuleFormService.class)).thenReturn(forms);
        new CommonBeanFactory().setApplicationContext(context);
        field.setId("field-1");
        ModuleFormConfigDTO config = new ModuleFormConfigDTO();
        config.setFields(topLevelFields);
        when(forms.getBusinessFormConfig(FormKey.CONTRACT_PAYMENT_PLAN.getKey(), "org-1"))
                .thenReturn(config);
        when(forms.getFlattenFormFields(FormKey.CONTRACT_PAYMENT_PLAN.getKey(), "org-1"))
                .thenReturn(List.of(field));
        doCallRealMethod().when(forms).setFieldBusinessParam(any());
        ResourceBatchEditRequest request = new ResourceBatchEditRequest();
        request.setFieldId(field.getId());
        request.setFieldValue(value);
        return new ContractPaymentPlanFieldService().getAndCheckBatchUpdateField(request, "org-1");
    }

    @Test
    @SuppressWarnings("unchecked")
    void agentUpdateChecksCustomerNameWithOrWithoutCustomFields() {
        InputField name = new InputField();
        name.setId("10001");
        name.setName("客户名称");
        name.setInternalKey("customerName");
        name.setType("INPUT");
        name.setRules(List.of(new RuleProp("unique")));
        InputField note = new InputField();
        note.setId("note");
        note.setType("INPUT");
        ModuleFormService forms = mock(ModuleFormService.class);
        when(forms.getAllFields(FormKey.CUSTOMER.getKey(), "org-1")).thenReturn(List.of(name, note));
        ApplicationContext context = mock(ApplicationContext.class);
        when(context.getBean(ModuleFormService.class)).thenReturn(forms);
        when(context.getBean(DefaultUidGenerator.class)).thenReturn(TestUidGenerators.create());
        new CommonBeanFactory().setApplicationContext(context);
        OrganizationContext.setOrganizationId("org-1");

        CustomerFieldService service = new CustomerFieldService();
        BaseMapper<CustomerField> fields = mock(BaseMapper.class);
        CommonMapper common = mock(CommonMapper.class);
        ReflectionTestUtils.setField(service, "customerFieldMapper", fields);
        ReflectionTestUtils.setField(service, "commonMapper", common);
        Customer customer = new Customer();
        customer.setId("customer-1");
        customer.setName("原客户");
        when(common.checkAddExist("customer", "name", "原客户", "org-1")).thenReturn(true);
        when(common.checkUpdateExist("customer", "name", "另一客户", "org-1", List.of("customer-1")))
                .thenReturn(true);
        var changes = List.of(new BaseModuleFieldValue("note", "首次补充"));

        service.updateModuleFieldByAgent(customer, List.of(), changes, "org-1", "user-1");
        verify(common).checkUpdateExist("customer", "name", "原客户", "org-1", List.of("customer-1"));
        verify(fields).batchInsert(argThat(rows -> rows.size() == 1
                && "customer-1".equals(rows.getFirst().getResourceId())
                && "首次补充".equals(rows.getFirst().getFieldValue())));

        customer.setName("另一客户");
        GenericException error = assertThrows(GenericException.class,
                () -> service.updateModuleFieldByAgent(customer, List.of(), changes, "org-1", "user-1"));
        assertEquals("DUPLICATE_VALUE", error.getReasonCode());

        // 仅改客户名时，省略自定义字段和显式传空集合都不能跳过业务查重。
        GenericException omitted = assertThrows(GenericException.class,
                () -> service.updateModuleFieldByAgent(customer, changes, null, "org-1", "user-1"));
        assertEquals("DUPLICATE_VALUE", omitted.getReasonCode());
        GenericException empty = assertThrows(GenericException.class,
                () -> service.updateModuleFieldByAgent(customer, List.of(), List.of(), "org-1", "user-1"));
        assertEquals("DUPLICATE_VALUE", empty.getReasonCode());
    }

    @Test
    @SuppressWarnings("unchecked")
    void agentCanAddContactEmailWithoutMatchingItsOwnUniquePhone() {
        PhoneField phone = new PhoneField();
        phone.setId("mobile");
        phone.setName("联系人手机");
        phone.setType("PHONE");
        phone.setRules(List.of(new RuleProp("unique")));
        InputField email = new InputField();
        email.setId("email");
        email.setType("INPUT");
        ModuleFormService forms = mock(ModuleFormService.class);
        when(forms.getAllFields(FormKey.CONTACT.getKey(), "org-1")).thenReturn(List.of(phone, email));
        ApplicationContext context = mock(ApplicationContext.class);
        when(context.getBean(ModuleFormService.class)).thenReturn(forms);
        when(context.getBean(DefaultUidGenerator.class)).thenReturn(TestUidGenerators.create());
        new CommonBeanFactory().setApplicationContext(context);
        OrganizationContext.setOrganizationId("org-1");

        CustomerContact contact = new CustomerContact();
        contact.setId("contact-1");
        CustomerContactField stored = new CustomerContactField();
        stored.setId("row-1");
        stored.setResourceId(contact.getId());
        stored.setFieldId(phone.getId());
        stored.setFieldValue("10001");
        CustomerContactField other = new CustomerContactField();
        other.setResourceId("contact-2");
        other.setFieldId(phone.getId());
        other.setFieldValue("10002");
        CustomerContactFieldService service = new CustomerContactFieldService();
        BaseMapper<CustomerContactField> fields = mock(BaseMapper.class);
        ReflectionTestUtils.setField(service, "customerContactFieldMapper", fields);
        ReflectionTestUtils.setField(service, "customerContactFieldBlobMapper", mock(BaseMapper.class));
        when(fields.selectListByLambda(any())).thenAnswer(call -> {
            LambdaQueryWrapper<CustomerContactField> query = call.getArgument(0);
            Map<String, Object> params = query.getParams();
            if (params.containsKey("array_resource_id")) {
                return List.of(stored);
            }
            return List.of(stored, other).stream()
                    .filter(row -> row.getFieldId().equals(params.get("field_id_eq")))
                    .filter(row -> row.getFieldValue().equals(params.get("field_value_eq")))
                    .filter(row -> !row.getResourceId().equals(params.get("resource_id_nq")))
                    .toList();
        });
        var original = List.of(new BaseModuleFieldValue("mobile", "10001"));
        var changes = List.of(original.getFirst(), new BaseModuleFieldValue("email", "user@example.com"));

        service.updateModuleFieldByAgent(contact, original, changes, "org-1", "user-1");
        verify(fields).batchInsert(argThat(rows -> rows.size() == 1
                && "contact-1".equals(rows.getFirst().getResourceId())
                && "email".equals(rows.getFirst().getFieldId())
                && "user@example.com".equals(rows.getFirst().getFieldValue())));

        var duplicate = List.of(new BaseModuleFieldValue("mobile", "10002"));
        GenericException error = assertThrows(GenericException.class,
                () -> service.updateModuleFieldByAgent(contact, original, duplicate, "org-1", "user-1"));
        assertEquals("DUPLICATE_VALUE", error.getReasonCode());
    }

    @Test
    void firstAgentFieldUpdateKeepsTheExistingSerialNumber() {
        SerialNumberField serial = new SerialNumberField();
        serial.setId("serial");
        serial.setType("SERIAL_NUMBER");
        serial.setSerialNumberRules(List.of("ABC"));
        AttachmentFixture fixture = attachmentFixture(List.of(serial));
        ApplicationContext context = (ApplicationContext) ReflectionTestUtils.getField(CommonBeanFactory.class, "context");
        when(context.getBean(DefaultUidGenerator.class)).thenReturn(TestUidGenerators.create());
        SerialNumGenerator generator = mock(SerialNumGenerator.class);
        ReflectionTestUtils.setField(fixture.service(), "serialNumGenerator", generator);
        CustomFormData record = new CustomFormData();
        record.setId("record-1");

        fixture.service().updateModuleFieldByAgent(record, List.of(),
                List.of(new BaseModuleFieldValue("serial", "ABC-007")), "org-1", "user-1");

        verifyNoInteractions(generator);
        verify(fixture.values()).batchInsert(argThat(rows -> rows.size() == 1
                && "ABC-007".equals(rows.getFirst().getFieldValue())));
    }

    @Test
    @SuppressWarnings("unchecked")
    void updateExistingBlobFieldUpdatesInsteadOfInsertingDuplicate() {
        BaseMapper<CustomFormDataField> fieldMapper = mock(BaseMapper.class);
        BaseMapper<CustomFormDataFieldBlob> blobMapper = mock(BaseMapper.class);
        ModuleFormService moduleFormService = mock(ModuleFormService.class);
        ApplicationContext context = mock(ApplicationContext.class);
        CustomFormDataFieldService service = new CustomFormDataFieldService();
        ReflectionTestUtils.setField(service, "fieldReferenceService", new FieldReferenceService());
        ReflectionTestUtils.setField(
                service, "customFormDataFieldMapper", fieldMapper);
        ReflectionTestUtils.setField(
                service, "customFormDataFieldBlobMapper", blobMapper);

        TextAreaField field = new TextAreaField();
        field.setId("description-field");
        field.setName("说明");
        field.setType("TEXTAREA");
        when(moduleFormService.getAllFields("form-1", "org-1"))
                .thenReturn(List.of(field));
        when(context.getBean(ModuleFormService.class))
                .thenReturn(moduleFormService);
        new CommonBeanFactory().setApplicationContext(context);
        OrganizationContext.setOrganizationId("org-1");
        CustomFormDataFieldService.setFormKey("form-1");

        CustomFormDataFieldBlob persisted = new CustomFormDataFieldBlob();
        persisted.setId("blob-row-1");
        persisted.setResourceId("record-1");
        persisted.setFieldId("description-field");
        persisted.setFieldValue("旧说明");
        when(fieldMapper.selectListByLambda(any())).thenReturn(List.of());
        when(blobMapper.selectListByLambda(any()))
                .thenReturn(List.of(persisted));

        CustomFormData record = new CustomFormData();
        record.setId("record-1");
        service.updateModuleField(
                record,
                "org-1",
                "user-1",
                List.of(new BaseModuleFieldValue(
                        "description-field", "新说明")),
                true);

        ArgumentCaptor<CustomFormDataFieldBlob> updated = ArgumentCaptor.forClass(CustomFormDataFieldBlob.class);
        verify(blobMapper).update(updated.capture());
        assertEquals("blob-row-1", updated.getValue().getId());
        assertEquals("新说明", updated.getValue().getFieldValue());
        verify(blobMapper, never()).batchInsert(any());
    }

    @Test
    void normalizationRemovesOnlyTrustedStaleAttachmentsWithoutChangingOriginalValues() {
        AttachmentField attachment = attachmentField("attachment");
        AttachmentField reference = attachmentField("reference");
        reference.setResourceFieldId("source-field");
        InputField text = new InputField();
        text.setId("text");
        text.setType("INPUT");
        AttachmentFixture fixture = attachmentFixture(List.of(attachment, reference, text));
        BaseModuleFieldValue original = new BaseModuleFieldValue("attachment",
                List.of("stale", "kept", "foreign-temp"));
        List<BaseModuleFieldValue> origins = List.of(original,
                new BaseModuleFieldValue("reference", List.of("reference-only")),
                new BaseModuleFieldValue("text", List.of("text-only")));
        List<BaseModuleFieldValue> submitted = new ArrayList<>(origins);
        submitted.set(0, new BaseModuleFieldValue("attachment",
                List.of("stale", "kept", "foreign-temp", "new-file", "unknown")));
        when(fixture.attachments().findStaleAttachmentReferences(List.of("stale", "kept", "foreign-temp")))
                .thenReturn(Set.of("stale"));

        fixture.service().normalizeAttachmentReferences("org-1", "record-1", submitted, origins);

        assertEquals(List.of("kept", "foreign-temp", "new-file", "unknown"), submitted.getFirst().getFieldValue());
        assertEquals(List.of("stale", "kept", "foreign-temp"), original.getFieldValue());
        assertNotSame(original, submitted.getFirst());
        assertEquals(List.of("reference-only"), submitted.get(1).getFieldValue());
        assertEquals(List.of("text-only"), submitted.get(2).getFieldValue());
        verify(fixture.attachments()).findStaleAttachmentReferences(List.of("stale", "kept", "foreign-temp"));
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void partialAttachmentChangesPreserveOtherAttachmentAndPictureFields(boolean clear) {
        PictureField picture = new PictureField();
        picture.setId("picture");
        picture.setType("PICTURE");
        List<BaseField> config = List.of(attachmentField("changed"), attachmentField("kept"), picture);
        AttachmentFixture fixture = attachmentFixture(config);
        when(fixture.blobs().selectListByLambda(any())).thenReturn(List.of(
                attachmentRow("changed", List.of("old-file")), attachmentRow("kept", List.of("kept-file"))));
        CustomFormDataField image = new CustomFormDataField();
        image.setFieldId("picture");
        image.setFieldValue("[\"kept-image\"]");
        when(fixture.values().selectListByLambda(any())).thenReturn(List.of(image));
        BaseModuleFieldValue change = new BaseModuleFieldValue("changed", clear ? List.of() : List.of("new-file"));

        fixture.service().processAttachmentFields("org-1", "record-1", "user-1", config,
                Map.of(change.getFieldId(), change));

        ArgumentCaptor<UploadTransferRequest> transfer = ArgumentCaptor.forClass(UploadTransferRequest.class);
        verify(fixture.attachments()).processTemp(transfer.capture());
        assertEquals(clear ? List.of("kept-file", "kept-image") : List.of("new-file", "kept-file", "kept-image"),
                transfer.getValue().getTempFileIds());
    }

    @Test
    void attachmentReadFailureCannotBeTreatedAsAnEmptyAttachmentSet() {
        AttachmentFixture fixture = attachmentFixture(List.of(attachmentField("attachment")));
        IllegalStateException failure = new IllegalStateException("附件字段读取失败");
        when(fixture.blobs().selectListByLambda(any())).thenThrow(failure);

        assertSame(failure, assertThrows(IllegalStateException.class,
                () -> fixture.service().processAttachmentFields("org-1", "record-1", "user-1",
                        List.of(attachmentField("attachment")), Map.of("attachment",
                                new BaseModuleFieldValue("attachment", List.of("new-file"))))));
        verifyNoInteractions(fixture.attachments());
    }

    @Test
    void strictResourceReadsPropagateDatabaseAndConversionFailures() {
        InputNumberField number = new InputNumberField();
        number.setId("number");
        number.setType("INPUT_NUMBER");
        AttachmentFixture fixture = attachmentFixture(List.of(number));
        ModuleFormService forms = CommonBeanFactory.getBean(ModuleFormService.class);
        when(forms.getFlattenFormFields("form-1", "org-1")).thenReturn(List.of(number));
        ReflectionTestUtils.setField(fixture.service(), "fieldReferenceService", new FieldReferenceService());
        CustomFormDataField stored = new CustomFormDataField();
        stored.setResourceId("record-1");
        stored.setFieldId("number");
        stored.setFieldValue("invalid-number");
        when(fixture.values().selectListByLambda(any())).thenReturn(List.of(stored));

        assertThrows(NumberFormatException.class,
                () -> fixture.service().getModuleFieldValuesByResourceIdStrict("record-1"));

        when(fixture.values().selectListByLambda(any())).thenReturn(List.of());
        IllegalStateException failure = new IllegalStateException("字段读取失败");
        when(fixture.blobs().selectListByLambda(any())).thenThrow(failure);
        assertSame(failure, assertThrows(IllegalStateException.class,
                () -> fixture.service().getModuleFieldValuesByResourceIdStrict("record-1")));
    }

    @Test
    void attachmentTransferFailureStopsFieldPersistence() {
        AttachmentFixture fixture = attachmentFixture(List.of(attachmentField("attachment")));
        IllegalStateException failure = new IllegalStateException("附件转存失败");
        doThrow(failure).when(fixture.attachments()).processTemp(any());
        CustomFormData record = new CustomFormData();
        record.setId("record-1");

        assertSame(failure, assertThrows(IllegalStateException.class,
                () -> fixture.service().saveModuleField(record, "org-1", "user-1",
                        List.of(new BaseModuleFieldValue("attachment", List.of("new-file"))), true)));
        verify(fixture.values(), never()).batchInsert(any());
        verify(fixture.blobs(), never()).batchInsert(any());
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void updatingExistingFieldsSynchronizesFinalAttachmentsInsteadOfOnlyNewFields(boolean changeAttachment) {
        TextAreaField note = new TextAreaField();
        note.setId("note");
        note.setType("TEXTAREA");
        AttachmentFixture fixture = attachmentFixture(List.of(attachmentField("attachment"), note));
        CustomFormDataFieldBlob storedAttachment = attachmentRow("attachment", List.of("old-file"));
        CustomFormDataFieldBlob storedNote = attachmentRow("note", List.of());
        storedNote.setFieldValue("旧说明");
        when(fixture.blobs().selectListByLambda(any())).thenReturn(List.of(storedAttachment, storedNote));
        when(fixture.blobs().update(any())).thenAnswer(invocation -> {
            CustomFormDataFieldBlob updated = invocation.getArgument(0);
            (storedAttachment.getId().equals(updated.getId()) ? storedAttachment : storedNote)
                    .setFieldValue(updated.getFieldValue());
            return 1;
        });
        CustomFormData record = new CustomFormData();
        record.setId("record-1");
        BaseModuleFieldValue change = changeAttachment
                ? new BaseModuleFieldValue("attachment", List.of("new-file"))
                : new BaseModuleFieldValue("note", "新说明");

        fixture.service().updateModuleField(record, "org-1", "user-1", List.of(change), true);

        ArgumentCaptor<UploadTransferRequest> transfer = ArgumentCaptor.forClass(UploadTransferRequest.class);
        var order = inOrder(fixture.blobs(), fixture.attachments());
        order.verify(fixture.blobs()).update(any());
        order.verify(fixture.attachments()).processTemp(transfer.capture());
        assertEquals(List.of(changeAttachment ? "new-file" : "old-file"), transfer.getValue().getTempFileIds());
        verify(fixture.blobs(), never()).batchInsert(any());
    }

    @Test
    void snapshotAndBlobUseTheSameSanitizedRichText() {
        RichTextField field = new RichTextField();
        field.setType("RICH_TEXT");
        field.setId("rich-text");
        AttachmentFixture fixture = attachmentFixture(List.of(field));
        DefaultUidGenerator generator = TestUidGenerators.create();
        ApplicationContext context = (ApplicationContext) ReflectionTestUtils.getField(CommonBeanFactory.class, "context");
        when(context.getBean(DefaultUidGenerator.class)).thenReturn(generator);
        RichTextImageService images = new RichTextImageService();
        ReflectionTestUtils.setField(images, "extRichTextImageMapper", mock(ExtRichTextImageMapper.class));
        ReflectionTestUtils.setField(fixture.service(), "richTextImageService", images);
        CustomFormData record = new CustomFormData();
        record.setId("record-1");
        Object clean = JSON.MAPPER.readTree("""
                {"version":1,"doc":{"type":"doc","content":[
                  {"type":"paragraph","content":[{"type":"text","text":"正文"}]}
                ]}}
                """);
        Object submittedDocument = JSON.parseObject("""
                {"version":1,"doc":{"type":"doc","content":[
                  {"type":"paragraph","content":[{"type":"text","text":"正文"}]},
                  {"type":"image","attrs":{"src":"https://example.com/p.png"}}
                ]}}
                """);
        List<BaseModuleFieldValue> submitted = new ArrayList<>(
                List.of(new BaseModuleFieldValue(field.getId(), submittedDocument)));

        fixture.service().saveModuleField(record, "org-1", "user-1", submitted, false);

        verify(fixture.blobs()).batchInsert(argThat(rows ->
                rows.size() == 1 && clean.equals(JSON.MAPPER.readTree(rows.getFirst().getFieldValue().toString()))));
        assertEquals(clean, submitted.getFirst().getFieldValue());
        ModuleFormConfigDTO config = new ModuleFormConfigDTO();
        config.setFields(new ArrayList<>(List.of(field)));
        List<BaseModuleFieldValue> snapshot = new ModuleFormService().resolveSnapshotFields(submitted, config,
                fixture.service(), record.getId());
        assertEquals(clean, snapshot.getFirst().getFieldValue());
    }

    private AttachmentField attachmentField(String id) {
        AttachmentField field = new AttachmentField();
        field.setId(id);
        field.setType("ATTACHMENT");
        return field;
    }

    private CustomFormDataFieldBlob attachmentRow(String fieldId, List<String> ids) {
        CustomFormDataFieldBlob row = new CustomFormDataFieldBlob();
        row.setId(fieldId + "-row");
        row.setResourceId("record-1");
        row.setFieldId(fieldId);
        row.setFieldValue(JSON.toJSONString(ids));
        return row;
    }

    @SuppressWarnings("unchecked")
    private AttachmentFixture attachmentFixture(List<BaseField> fields) {
        CustomFormDataFieldService service = new CustomFormDataFieldService();
        BaseMapper<CustomFormDataField> values = mock(BaseMapper.class);
        BaseMapper<CustomFormDataFieldBlob> blobs = mock(BaseMapper.class);
        AttachmentService attachments = mock(AttachmentService.class);
        ModuleFormService forms = mock(ModuleFormService.class);
        when(forms.getAllFields("form-1", "org-1")).thenReturn(fields);
        when(values.selectListByLambda(any())).thenReturn(List.of());
        when(blobs.selectListByLambda(any())).thenReturn(List.of());
        ApplicationContext context = mock(ApplicationContext.class);
        when(context.getBean(ModuleFormService.class)).thenReturn(forms);
        when(context.getBean(AttachmentService.class)).thenReturn(attachments);
        new CommonBeanFactory().setApplicationContext(context);
        OrganizationContext.setOrganizationId("org-1");
        CustomFormDataFieldService.setFormKey("form-1");
        ReflectionTestUtils.setField(service, "customFormDataFieldMapper", values);
        ReflectionTestUtils.setField(service, "customFormDataFieldBlobMapper", blobs);
        return new AttachmentFixture(service, values, blobs, attachments);
    }

    private record AttachmentFixture(CustomFormDataFieldService service, BaseMapper<CustomFormDataField> values,
            BaseMapper<CustomFormDataFieldBlob> blobs, AttachmentService attachments) {
    }

    @Test
    @SuppressWarnings("unchecked")
    void singleResourceReadRemainsTolerant() {
        BaseMapper<CustomFormDataField> fieldMapper = mock(BaseMapper.class);
        BaseMapper<CustomFormDataFieldBlob> blobMapper = mock(BaseMapper.class);
        ModuleFormService moduleFormService = mock(ModuleFormService.class);
        ApplicationContext context = mock(ApplicationContext.class);
        CustomFormDataFieldService service = new CustomFormDataFieldService();
        ReflectionTestUtils.setField(service, "fieldReferenceService", new FieldReferenceService());
        ReflectionTestUtils.setField(service, "customFormDataFieldMapper", fieldMapper);
        ReflectionTestUtils.setField(service, "customFormDataFieldBlobMapper", blobMapper);

        when(context.getBean(ModuleFormService.class)).thenReturn(moduleFormService);
        new CommonBeanFactory().setApplicationContext(context);
        OrganizationContext.setOrganizationId("org-1");
        CustomFormDataFieldService.setFormKey("form-1");

        CustomFormDataField persisted = new CustomFormDataField();
        persisted.setResourceId("record-1");
        persisted.setFieldId("number-field");
        persisted.setFieldValue("not-a-number");
        when(fieldMapper.selectListByLambda(any())).thenReturn(List.of(persisted));
        when(blobMapper.selectListByLambda(any())).thenReturn(List.of());

        when(moduleFormService.getFlattenFormFields("form-1", "org-1"))
                .thenReturn(List.of());
        assertEquals(List.of(), service.getModuleFieldValuesByResourceId("record-1"));
        assertEquals(0, service.getResourceFieldMap(List.of("record-1"), true).size());

        InputNumberField numberField = new InputNumberField();
        numberField.setId("number-field");
        numberField.setType("INPUT_NUMBER");
        when(moduleFormService.getFlattenFormFields("form-1", "org-1"))
                .thenReturn(List.of(numberField));
        assertEquals(List.of(), service.getModuleFieldValuesByResourceId("record-1"));

        when(fieldMapper.selectListByLambda(any())).thenReturn(List.of());
        when(blobMapper.selectListByLambda(any()))
                .thenThrow(new IllegalStateException("blob read failed"));
        assertEquals(List.of(), service.getModuleFieldValuesByResourceId("record-1"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void emptySubtableRowIsPersistedAndSparseRowsRemainReadable() {
        BaseMapper<CustomFormDataField> fieldMapper = mock(BaseMapper.class);
        BaseMapper<CustomFormDataFieldBlob> blobMapper = mock(BaseMapper.class);
        ModuleFormService moduleFormService = mock(ModuleFormService.class);
        DefaultUidGenerator uidGenerator = TestUidGenerators.create();
        ApplicationContext context = mock(ApplicationContext.class);
        CustomFormDataFieldService service = new CustomFormDataFieldService();
        ReflectionTestUtils.setField(service, "fieldReferenceService", new FieldReferenceService());
        ReflectionTestUtils.setField(service, "customFormDataFieldMapper", fieldMapper);
        ReflectionTestUtils.setField(service, "customFormDataFieldBlobMapper", blobMapper);

        when(context.getBean(ModuleFormService.class)).thenReturn(moduleFormService);
        when(context.getBean(DefaultUidGenerator.class)).thenReturn(uidGenerator);
        new CommonBeanFactory().setApplicationContext(context);
        OrganizationContext.setOrganizationId("org-1");
        CustomFormDataFieldService.setFormKey("form-1");

        InputField childField = new InputField();
        childField.setId("child-field");
        childField.setType("INPUT");
        ProductSubField subtable = new ProductSubField();
        subtable.setId("subtable-field");
        subtable.setType("SUB_PRODUCT");
        subtable.setSubFields(List.of(childField));

        List<Map<String, Object>> rows = List.of(
                Map.of("id", "row-1"),
                Map.of("id", "row-2", "child-field", "保留值"));
        List<CustomFormDataField> savedFields = new ArrayList<>();
        service.saveSubFieldValue(
                "record-1",
                subtable,
                new BaseModuleFieldValue("subtable-field", rows),
                savedFields,
                new ArrayList<>());

        assertEquals(2, savedFields.size());
        assertEquals("id", savedFields.getFirst().getFieldId());
        assertEquals("1", savedFields.getFirst().getRowId());
        assertEquals("row-1", savedFields.getFirst().getBizId());
        assertEquals("2", savedFields.get(1).getRowId());

        when(fieldMapper.selectListByLambda(any())).thenReturn(List.of(savedFields.get(1)));
        when(blobMapper.selectListByLambda(any())).thenReturn(List.of());
        when(moduleFormService.getFlattenFormFields("form-1", "org-1"))
                .thenReturn(List.of(subtable, childField));

        List<BaseModuleFieldValue> values = service.getModuleFieldValuesByResourceId("record-1");
        assertEquals(1, values.size());
        List<Map<String, Object>> restoredRows = (List<Map<String, Object>>) values.getFirst().getFieldValue();
        assertEquals(2, restoredRows.size());
        assertNotNull(restoredRows.getFirst().get("id"));
        assertEquals("row-2", restoredRows.get(1).get("id"));
        assertEquals("保留值", restoredRows.get(1).get("child-field"));

        // 还原上下文后，静态缓存的生成器仍须持续生成唯一 ID。
        new CommonBeanFactory().setApplicationContext(previousContext);
        assertNotEquals(IDGenerator.nextStr(), IDGenerator.nextStr());
    }
}
