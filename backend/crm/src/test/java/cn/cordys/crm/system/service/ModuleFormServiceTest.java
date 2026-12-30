package cn.cordys.crm.system.service;

import cn.cordys.common.constants.BusinessModuleField;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.dto.ExportHeadDTO;
import cn.cordys.common.dto.FormOptionDTO;
import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.response.handler.ResultResponseBodyAdvice;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.service.FieldSourceServiceProvider;
import cn.cordys.common.uid.SerialNumGenerator;
import cn.cordys.common.util.JSON;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.customer.dto.CustomerOptionSource;
import cn.cordys.crm.customer.dto.response.CustomerContactListResponse;
import cn.cordys.crm.follow.dto.response.FollowUpPlanListResponse;
import cn.cordys.crm.system.constants.FieldSourceType;
import cn.cordys.crm.system.controller.ModuleFormController;
import cn.cordys.crm.system.domain.ModuleField;
import cn.cordys.crm.system.domain.ModuleFieldBlob;
import cn.cordys.crm.system.domain.ModuleForm;
import cn.cordys.crm.system.domain.ModuleFormBlob;
import cn.cordys.crm.system.dto.field.DatasourceField;
import cn.cordys.crm.system.dto.field.DatasourceMultipleField;
import cn.cordys.crm.system.dto.field.InputField;
import cn.cordys.crm.system.dto.field.SelectField;
import cn.cordys.crm.system.dto.field.SerialNumberField;
import cn.cordys.crm.system.dto.field.StatisticField;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.dto.field.base.SubField;
import cn.cordys.crm.system.dto.form.FormProp;
import cn.cordys.crm.system.dto.request.ModuleFormSaveRequest;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.dto.response.RelatedFormDTO;
import cn.cordys.crm.system.mapper.ExtModuleFieldMapper;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import java.util.Set;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContext;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ModuleFormServiceTest {
    private MessageSource previousMessageSource;
    private LocaleContext previousLocaleContext;

    @BeforeEach
    void configureMessages() {
        previousMessageSource = (MessageSource) ReflectionTestUtils.getField(Translator.class, "messageSource");
        previousLocaleContext = LocaleContextHolder.getLocaleContext();
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/cordys-crm");
        messages.setDefaultEncoding("UTF-8");
        new Translator().setMessageSource(messages);
        LocaleContextHolder.setLocale(Locale.SIMPLIFIED_CHINESE);
    }

    @AfterEach
    void restoreMessages() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        new Translator().setMessageSource(previousMessageSource);
        LocaleContextHolder.setLocaleContext(previousLocaleContext);
    }

    @ParameterizedTest
    @ValueSource(strings = { "customer", "clue", "customer_contact", "sys_user" })
    void poolColumnsAreSelectedOnlyForCustomersAndLeads(String table) {
        Configuration config = new Configuration();
        config.addMapper(ExtModuleFieldMapper.class);
        var statement = config.getMappedStatement(ExtModuleFieldMapper.class.getName() + ".getSourceOptionsByIds");
        String sql = statement.getBoundSql(Map.of("tableName", table, "ids", List.of("id"))).getSql();
        boolean poolSource = Set.of("customer", "clue").contains(table);
        assertEquals(poolSource, sql.contains("in_shared_pool"));
        assertEquals(poolSource, sql.contains("pool_id"));
        assertEquals(FormOptionDTO.class, statement.getResultMaps().getFirst().getType());
    }

    @Test
    void customerAndLeadOptionsAreBatchedAndAssignedToTheirOwnFields() {
        ModuleFormService service = new ModuleFormService();
        var mapper = mock(ExtModuleFieldMapper.class);
        ReflectionTestUtils.setField(service, "extModuleFieldMapper", mapper);
        var customer = new DatasourceField();
        customer.setId("customer-field");
        customer.setBusinessKey("customerId");
        customer.setType("DATA_SOURCE");
        customer.setDataSourceType("CUSTOMER");
        var related = new DatasourceMultipleField();
        related.setId("related");
        related.setType("DATA_SOURCE_MULTIPLE");
        related.setDataSourceType("CUSTOMER");
        var lead = new DatasourceField();
        lead.setId("lead");
        lead.setType("DATA_SOURCE");
        lead.setDataSourceType("CLUE");
        var sub = new SubField();
        sub.setId("lines");
        sub.setSubFields(List.of(lead));
        var config = new ModuleFormConfigDTO();
        config.setFields(List.of(customer, related, sub));

        var pooled = new FormOptionDTO("one", "公海客户", true, "customers");
        var privateCustomer = new FormOptionDTO("two", "客户", false, null);
        var pooledLead = new FormOptionDTO("one", "线索", true, "leads");
        when(mapper.getSourceOptionsByIds(eq("customer"), any())).thenReturn(List.of(pooled, privateCustomer));
        when(mapper.getSourceOptionsByIds("clue", List.of("one"))).thenReturn(List.of(pooledLead));

        var options = service.getOptionMap(config, List.of(
                new BaseModuleFieldValue("customerId", "one"),
                new BaseModuleFieldValue("related", List.of("one", "two", "one")),
                new BaseModuleFieldValue("lines", List.of(Map.of("lead", "one")))));

        assertEquals(List.of(pooled), options.get("customerId"));
        assertEquals(List.of(pooled, privateCustomer), options.get("related"));
        assertEquals(List.of(pooledLead), options.get("lead"));
        verify(mapper).getSourceOptionsByIds(eq("customer"), argThat(ids -> ids.size() == 2
                && ids.containsAll(List.of("one", "two"))));
    }

    @Test
    void businessOptionsKeepMaskedNamesAndDeletedReferences() {
        var service = new ModuleFormService();
        var mapper = mock(ExtModuleFieldMapper.class);
        ReflectionTestUtils.setField(service, "extModuleFieldMapper", mapper);
        var row = new CustomerContactListResponse();
        row.setCustomerId("c");
        row.setCustomerName("***");
        row.setInCustomerPool(true);
        row.setPoolId("pool");
        assertEquals(List.of(new FormOptionDTO("c", "***", true, "pool")),
                service.getBusinessFieldOption(List.of(row, row), CustomerOptionSource::toCustomerOption));
        verifyNoInteractions(mapper);

        var missing = service.getSourceOptionMap(FieldSourceType.CLUE, List.of("gone", "gone", ""));
        assertEquals(Map.of("gone", new FormOptionDTO("gone", "")), missing);
        verify(mapper).getSourceOptionsByIds("clue", List.of("gone"));
    }

    @Test
    void snapshotKeepsHistoricalNamesAndRefreshesPoolMembership() {
        var service = new ModuleFormService();
        var mapper = mock(ExtModuleFieldMapper.class);
        ReflectionTestUtils.setField(service, "extModuleFieldMapper", mapper);
        when(mapper.getSourceOptionsByIds("customer", List.of("c")))
                .thenReturn(List.of(new FormOptionDTO("c", "客户新名", true, "new")));
        when(mapper.getSourceOptionsByIds("clue", List.of("l")))
                .thenReturn(List.of(new FormOptionDTO("l", "线索新名", false, null)));
        var customer = new FormOptionDTO("c", "客户旧名");
        var lead = new FormOptionDTO("l", "线索旧名", true, "old");
        var other = new FormOptionDTO("c", "成员");
        service.refreshSnapshotPoolOptions("""
                {"fields":[{"id":"lead","type":"DATA_SOURCE_MULTIPLE","dataSourceType":"CLUE"}]}
                """, Map.of("customerId", List.of(customer), "lines.lead", List.of(lead), "owner", List.of(other)));

        assertEquals(new FormOptionDTO("c", "客户旧名", true, "new"), customer);
        assertEquals(new FormOptionDTO("l", "线索旧名", false, null), lead);
        assertNull(other.getInSharedPool());
    }

    @Test
    void followPlanOptionsKeepUnresolvedOwnerIdsWithoutNullLabels() {
        ModuleFormService service = new ModuleFormService();
        FollowUpPlanListResponse active = new FollowUpPlanListResponse();
        active.setOwner("active");
        active.setOwnerName("张三");
        FollowUpPlanListResponse former = new FollowUpPlanListResponse();
        former.setOwner("former");
        FollowUpPlanListResponse unassigned = new FollowUpPlanListResponse();

        List<FormOptionDTO> options = service.getBusinessFieldOption(List.of(active, former, former, unassigned),
                FollowUpPlanListResponse::getOwner, FollowUpPlanListResponse::getOwnerName);

        assertEquals(List.of(new FormOptionDTO("active", "张三"), new FormOptionDTO("former", "")), options);
        assertEquals(List.of(new FormOptionDTO("former", "")), service.getBusinessFieldOption(List.of(former),
                FollowUpPlanListResponse::getOwner, FollowUpPlanListResponse::getOwnerName));
        assertEquals("former", former.getOwner());
        assertNull(former.getOwnerName());
    }

    @Test
    @SuppressWarnings("unchecked")
    void migratesContractTabsOnceUsingTheOrganizationsFields() {
        ModuleFormService service = new ModuleFormService();
        BaseMapper<ModuleForm> forms = mock(BaseMapper.class);
        BaseMapper<ModuleFormBlob> blobs = mock(BaseMapper.class);
        BaseMapper<ModuleField> fields = mock(BaseMapper.class);
        BaseMapper<ModuleFieldBlob> props = mock(BaseMapper.class);
        ReflectionTestUtils.setField(service, "moduleFormMapper", forms);
        ReflectionTestUtils.setField(service, "moduleFormBlobMapper", blobs);
        ReflectionTestUtils.setField(service, "moduleFieldMapper", fields);
        ReflectionTestUtils.setField(service, "moduleFieldBlobMapper", props);

        ModuleForm contract = relatedTabForm(FormKey.CONTRACT);
        ModuleForm customer = relatedTabForm(FormKey.CUSTOMER);
        ModuleForm invoice = relatedTabForm(FormKey.INVOICE);
        ModuleForm record = relatedTabForm(FormKey.CONTRACT_PAYMENT_RECORD);
        ModuleForm plan = relatedTabForm(FormKey.CONTRACT_PAYMENT_PLAN);
        ModuleFormBlob contractBlob = new ModuleFormBlob();
        contractBlob.setId(contract.getId());
        contractBlob.setProp("""
                {"detailTabs":[{"name":"我的发票","enable":false,"internalKey":"CONTRACT_INVOICE",
                    "relatedForm":{"id":"invoice"},"relatedField":{"id":"outdated"}},
                    {"name":"回款流水","enable":true,"internalKey":"CONTRACT_PAYMENT_RECORD"},
                    {"name":"分期回款","enable":false,"internalKey":"CONTRACT_PAYMENT_PLAN"}]}
                """);
        ModuleFormBlob customerBlob = new ModuleFormBlob();
        customerBlob.setId(customer.getId());
        customerBlob.setProp("""
                {"detailTabs":[{"name":"发票","enable":true,"internalKey":"CUSTOMER_INVOICE"},
                    {"name":"收款","enable":false,"internalKey":"CUSTOMER_PAYMENT_RECORD"},
                    {"name":"计划","enable":true,"internalKey":"CUSTOMER_PAYMENT_PLAN"}]}
                """);
        when(forms.selectListByLambda(any())).thenAnswer(
                invocation -> invocation.getArgument(0, LambdaQueryWrapper.class).getParams().containsValue("org")
                        ? List.of(invoice, record, plan)
                        : List.of(contract, customer));
        when(blobs.selectByIds(List.of(contract.getId(), customer.getId())))
                .thenReturn(List.of(contractBlob, customerBlob));
        ModuleField contractField = new ModuleField();
        contractField.setId("org-field");
        contractField.setFormId(invoice.getId());
        contractField.setInternalKey("invoiceContract");
        contractField.setName("合同");
        ModuleFieldBlob fieldBlob = new ModuleFieldBlob();
        fieldBlob.setId(contractField.getId());
        fieldBlob.setProp("""
                {"type":"DATA_SOURCE","dataSourceType":"CONTRACT"}
                """);
        ModuleField recordField = new ModuleField();
        recordField.setId("record-field");
        recordField.setFormId(record.getId());
        recordField.setInternalKey("contractPaymentRecordContract");
        recordField.setName("合同名称");
        ModuleFieldBlob recordFieldBlob = new ModuleFieldBlob();
        recordFieldBlob.setId(recordField.getId());
        recordFieldBlob.setProp(fieldBlob.getProp());
        ModuleField planField = new ModuleField();
        planField.setId("plan-field");
        planField.setFormId(plan.getId());
        planField.setInternalKey("contractPaymentPlanContract");
        planField.setName("合同名称");
        ModuleFieldBlob planFieldBlob = new ModuleFieldBlob();
        planFieldBlob.setId(planField.getId());
        planFieldBlob.setProp(fieldBlob.getProp());
        when(fields.selectListByLambda(any())).thenReturn(List.of(contractField, recordField, planField));
        when(props.selectListByLambda(any())).thenReturn(List.of(fieldBlob, recordFieldBlob, planFieldBlob));

        service.initInternalDetailTabs();
        String migratedContract = contractBlob.getProp();
        String migratedCustomer = customerBlob.getProp();
        service.initInternalDetailTabs();
        assertEquals(migratedContract, contractBlob.getProp());
        assertEquals(migratedCustomer, customerBlob.getProp());

        FormProp prop = JSON.parseObject(contractBlob.getProp(), FormProp.class);
        var tab = prop.getDetailTabs().getFirst();
        assertNull(tab.getInternalKey());
        assertEquals("我的发票", tab.getName());
        assertEquals(false, tab.getEnable());
        assertEquals("invoice", tab.getRelatedForm().getIdAsString());
        assertEquals("org-field", tab.getRelatedField().getIdAsString());
        var paymentTab = prop.getDetailTabs().get(1);
        assertNull(paymentTab.getInternalKey());
        assertEquals("回款流水", paymentTab.getName());
        assertTrue(paymentTab.getEnable());
        assertEquals("contractPaymentRecord", paymentTab.getRelatedForm().getIdAsString());
        assertEquals("record-field", paymentTab.getRelatedField().getIdAsString());
        var planTab = prop.getDetailTabs().get(2);
        assertNull(planTab.getInternalKey());
        assertEquals("分期回款", planTab.getName());
        assertEquals(false, planTab.getEnable());
        assertEquals("contractPaymentPlan", planTab.getRelatedForm().getIdAsString());
        assertEquals("plan-field", planTab.getRelatedField().getIdAsString());
        assertTrue(JSON.parseObject(customerBlob.getProp(), FormProp.class).getDetailTabs().stream()
                .noneMatch(item -> "CUSTOMER_INVOICE".equals(item.getInternalKey())
                        || "CUSTOMER_PAYMENT_RECORD".equals(item.getInternalKey())
                        || "CUSTOMER_PAYMENT_PLAN".equals(item.getInternalKey())
                        || item.getRelatedForm() != null && List.of("invoice", "contractPaymentRecord", "contractPaymentPlan")
                                .contains(item.getRelatedForm().getIdAsString())));

        prop.setDetailTabs(List.of());
        contractBlob.setProp(JSON.toJSONString(prop));
        service.initInternalDetailTabs();
        assertTrue(JSON.parseObject(contractBlob.getProp(), FormProp.class).getDetailTabs().stream()
                .noneMatch(item -> item.getRelatedForm() != null && List.of("invoice", "contractPaymentRecord", "contractPaymentPlan")
                                .contains(item.getRelatedForm().getIdAsString())));

        contractBlob.setProp("{}");
        service.initInternalDetailTabs();
        service.initInternalDetailTabs();
        var defaultTabs = JSON.parseObject(contractBlob.getProp(), FormProp.class).getDetailTabs();
        for (String fieldId : List.of("plan-field", "record-field", "org-field")) {
            assertEquals(1, defaultTabs.stream().filter(item -> item.getRelatedField() != null
                    && fieldId.equals(item.getRelatedField().getIdAsString())).count());
        }
    }

    private ModuleForm relatedTabForm(FormKey key) {
        ModuleForm form = new ModuleForm();
        form.setOrganizationId("org");
        form.setFormKey(key.getKey());
        form.setId("org-" + key.getKey());
        return form;
    }

    @ParameterizedTest
    @ValueSource(strings = { "yyyy-Q", "MM-dd", "yyMMdd", "yyyy-dd", "yyyy-M-d", "YYYYMMdd", "yyyy-MM-dd'",
            "yyyy-MM-dd HH:mm:ss", "yyyyMMddHHmmss", "yyyyMMdd'T'HHmmss", "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd h:mm:ss a" })
    @SuppressWarnings("unchecked")
    void invalidSerialDateRejectsTheEntireSaveBeforeAnyMapperCall(String pattern) {
        BaseMapper<ModuleForm> formMapper = mock(BaseMapper.class);
        BaseMapper<ModuleFormBlob> formBlobMapper = mock(BaseMapper.class);
        BaseMapper<ModuleField> fieldMapper = mock(BaseMapper.class);
        ExtModuleFieldMapper extFieldMapper = mock(ExtModuleFieldMapper.class);
        ModuleFormService service = new ModuleFormService();
        ReflectionTestUtils.setField(service, "moduleFormMapper", formMapper);
        ReflectionTestUtils.setField(service, "moduleFormBlobMapper", formBlobMapper);
        ReflectionTestUtils.setField(service, "moduleFieldMapper", fieldMapper);
        ReflectionTestUtils.setField(service, "extModuleFieldMapper", extFieldMapper);
        ModuleFormSaveRequest request = new ModuleFormSaveRequest();
        request.setFormKey("custom-form-id");
        request.setFormProp(new FormProp());
        request.setFields(formFields(serialField("field-1", pattern)));

        GenericException error = assertThrows(GenericException.class,
                () -> service.saveWithoutLog(request, "user", "org"));

        assertEquals("日期规则不合法", error.getMessage());
        verifyNoInteractions(formMapper, formBlobMapper, fieldMapper, extFieldMapper);
        assertNull(service.previewSerialNumberDate(pattern));
    }

    @ParameterizedTest
    @ValueSource(strings = { "yyyy", "yyyyMM", "yyyy/MM", "yyyyMMdd", "yyyy-MM-dd", "yyyy/MM/dd",
            "yyyy-MM" })
    void validPatternsPassTheSharedSaveValidation(String pattern) {
        ModuleFormService service = new ModuleFormService();
        assertDoesNotThrow(() -> service.preCheckForFieldSave("custom-form-id",
                formFields(serialField("field-1", pattern)), "org"));
        String before = new SimpleDateFormat(pattern).format(new Date());
        String preview = service.previewSerialNumberDate(pattern);
        String after = new SimpleDateFormat(pattern).format(new Date());
        assertTrue(preview.equals(before) || preview.equals(after));
    }

    @ParameterizedTest
    @ValueSource(strings = {"quotationTotalAmount", "contractTotalAmount", "orderAmount"})
    void builtInFormulaAmountsHaveNoValidationRules(String internalKey) throws Exception {
        try (var template = getClass().getResourceAsStream("/form/field.json")) {
            var amount = JSON.MAPPER.readTree(template).findParents("internalKey").stream()
                    .filter(field -> internalKey.equals(field.path("internalKey").asText()))
                    .findFirst().orElseThrow();
            assertEquals("FORMULA", amount.path("type").asText());
            assertTrue(amount.path("rules").isEmpty());
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void readingLegacyFieldsClearsOnlyFormulaValidationRules() {
        BaseMapper<ModuleField> fieldMapper = mock(BaseMapper.class);
        BaseMapper<ModuleFieldBlob> blobMapper = mock(BaseMapper.class);
        ModuleFormService service = new ModuleFormService();
        ReflectionTestUtils.setField(service, "moduleFieldMapper", fieldMapper);
        ReflectionTestUtils.setField(service, "moduleFieldBlobMapper", blobMapper);

        ModuleField total = new ModuleField();
        total.setId("total");
        total.setType("FORMULA");
        total.setInternalKey("contractTotalAmount");
        total.setPos(0L);
        ModuleField products = new ModuleField();
        products.setId("products");
        products.setType("SUB_PRODUCT");
        products.setPos(1L);
        ModuleFieldBlob totalBlob = new ModuleFieldBlob();
        totalBlob.setId(total.getId());
        totalBlob.setProp("""
                {"id":"total","type":"FORMULA","rules":[{"key":"required"},{"key":"unique"}]}
                """);
        ModuleFieldBlob productsBlob = new ModuleFieldBlob();
        productsBlob.setId(products.getId());
        productsBlob.setProp("""
                {"id":"products","type":"SUB_PRODUCT","subFields":[
                  {"id":"copy","type":"FORMULA","rules":[{"key":"required"},{"key":"unique"}]},
                  {"id":"name","type":"INPUT","defaultValueType":"formula","formula":"1",
                   "rules":[{"key":"required"},{"key":"unique"}]}
                ]}
                """);
        when(fieldMapper.selectListByLambda(any())).thenReturn(new ArrayList<>(List.of(total, products)));
        when(blobMapper.selectListByLambda(any())).thenReturn(List.of(totalBlob, productsBlob));

        List<BaseField> fields = service.getAllFields("form");
        assertTrue(fields.getFirst().getRules().isEmpty());
        List<BaseField> subFields = ((SubField) fields.getLast()).getSubFields();
        assertTrue(subFields.getFirst().getRules().isEmpty());
        assertTrue(subFields.getLast().needRequireCheck());
        assertTrue(subFields.getLast().needRepeatCheck());
    }

    @Test
    @SuppressWarnings("unchecked")
    void customSerialDateSurvivesFieldPersistenceAndReadback() {
        BaseMapper<ModuleField> fieldMapper = mock(BaseMapper.class);
        BaseMapper<ModuleFieldBlob> blobMapper = mock(BaseMapper.class);
        ModuleFormService service = new ModuleFormService();
        ReflectionTestUtils.setField(service, "moduleFieldMapper", fieldMapper);
        ReflectionTestUtils.setField(service, "moduleFieldBlobMapper", blobMapper);
        SerialNumberField serial = serialField("field-1", "yyyy-MM-dd");
        serial.setPrefixType("custom");
        List<ModuleField> storedFields = new ArrayList<>();
        List<ModuleFieldBlob> storedBlobs = new ArrayList<>();
        doAnswer(invocation -> {
            storedFields.addAll(invocation.getArgument(0));
            return null;
        }).when(fieldMapper).batchInsert(any());
        doAnswer(invocation -> {
            storedBlobs.addAll(invocation.getArgument(0));
            return null;
        }).when(blobMapper).batchInsert(any());
        when(fieldMapper.selectListByLambda(any())).thenReturn(storedFields);
        when(blobMapper.selectListByLambda(any())).thenReturn(storedBlobs);

        service.saveFields(List.of(serial), "form", "user");
        SerialNumberField restored = (SerialNumberField) service.getAllFields("form").getFirst();

        assertEquals(serial.getSerialNumberRules(), restored.getSerialNumberRules());
        assertEquals("yyyy-MM-dd", restored.getSerialNumberRules().get(2));
    }

    @Test
    void savingChangedPrefixCleansThePreviousCounters() {
        SerialNumberField previous = serialField("field-1", "yyyyMMdd");
        SerialNumberField current = serialField("field-1", "yyyyMMdd");
        current.setSerialNumberRules(List.of("X", "-", "yyyyMMdd", "-", "6"));
        var fixture = serialSaveFixture(previous, current);
        TransactionSynchronizationManager.initSynchronization();

        fixture.service().saveWithoutLog(fixture.request(), "user", "org");

        verifyNoInteractions(fixture.generator(), fixture.transactionManager());
        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        verify(fixture.generator()).cleanUnusedRules("org", "custom-form-id", current.getSerialNumberRules(), false);
        verify(fixture.transactionManager()).getTransaction(argThat(definition -> definition.isReadOnly()
                && definition.getPropagationBehavior() == TransactionDefinition.PROPAGATION_REQUIRES_NEW));
    }

    @Test
    void dateChangeAndFormulaPrefixChangeTriggerCleanupButRollbackDoesNot() {
        var fixture = serialSaveFixture(serialField("field-1", "yyyyMM"), serialField("field-1", "yyyyMMdd"));
        TransactionSynchronizationManager.initSynchronization();
        fixture.service().saveWithoutLog(fixture.request(), "user", "org");

        assertEquals(1, TransactionSynchronizationManager.getSynchronizations().size());
        TransactionSynchronizationManager.getSynchronizations().forEach(
                synchronization -> synchronization.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
        verifyNoInteractions(fixture.generator(), fixture.transactionManager());
        TransactionSynchronizationManager.clearSynchronization();

        SerialNumberField formula = serialField("field-1", "yyyyMM");
        formula.setPrefixType(SerialNumberField.FORMULA);
        formula.setFormula("客户名称");
        var formulaFixture = serialSaveFixture(serialField("field-1", "yyyyMM"), formula);
        formulaFixture.service().saveWithoutLog(formulaFixture.request(), "user", "org");
        verify(formulaFixture.generator()).cleanUnusedRules("org", "custom-form-id", formula.getSerialNumberRules(),
                true);
    }

    @ParameterizedTest
    @ValueSource(strings = { "yyyy/MM/dd", "yyyy-MM-dd" })
    void unchangedPrefixAndPeriodDoNotCleanWhenDisplayPropertiesChange(String pattern) {
        SerialNumberField previous = serialField("field-1", "yyyy/MM/dd");
        SerialNumberField current = serialField("field-1", pattern);
        previous.setPrefixType("custom");
        current.setName("新的字段名称");
        current.setSerialNumberRules(List.of("Opp", "/", pattern, "_", "8"));
        var fixture = serialSaveFixture(previous, current);

        fixture.service().saveWithoutLog(fixture.request(), "user", "org");

        verifyNoInteractions(fixture.generator(), fixture.transactionManager());
    }

    @Test
    void historicalDateRuleCanBeCorrectedToSupportedPattern() {
        SerialNumberField current = serialField("field-1", "yyyy-MM-dd");
        var fixture = serialSaveFixture(serialField("field-1", "yyyy-MM-dd HH:mm:ss"), current);

        assertDoesNotThrow(() -> fixture.service().saveWithoutLog(fixture.request(), "user", "org"));

        verify(fixture.generator()).cleanUnusedRules("org", "custom-form-id", current.getSerialNumberRules(), false);
    }

    @Test
    void propertyOnlySaveDoesNotReadOldFieldsOrCleanCounters() {
        var fixture = serialSaveFixture(serialField("field-1", "yyyyMM"), serialField("field-1", "yyyyMMdd"));
        fixture.request().setFields(null);

        fixture.service().saveWithoutLog(fixture.request(), "user", "org");

        verify(fixture.service(), never()).getAllFields("form-row-id");
        verifyNoInteractions(fixture.generator(), fixture.transactionManager());
    }

    @Test
    void delayedCallbackUsesTheLatestCommittedRulesInsteadOfTheSavedSnapshot() {
        SerialNumberField saved = serialField("field-1", "yyyyMMdd");
        var fixture = serialSaveFixture(serialField("field-1", "yyyyMM"), saved);
        TransactionSynchronizationManager.initSynchronization();
        fixture.service().saveWithoutLog(fixture.request(), "user", "org");
        SerialNumberField latest = serialField("field-1", "yyyyMMdd");
        latest.setSerialNumberRules(List.of("X", "-", "yyyyMMdd", "-", "6"));
        doReturn(formFields(latest)).when(fixture.service()).getAllFields("form-row-id");

        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);

        verify(fixture.generator()).cleanUnusedRules("org", "custom-form-id", latest.getSerialNumberRules(), false);
    }

    @Test
    void invalidSaveAndFailedReadbackDoNotCleanCounters() {
        var fixture = serialSaveFixture(serialField("field-1", "yyyyMM"), serialField("field-1", "yyyyMMddHHmmss"));
        assertThrows(GenericException.class, () -> fixture.service().saveWithoutLog(fixture.request(), "user", "org"));
        verifyNoInteractions(fixture.generator(), fixture.transactionManager());

        fixture.request().setFields(formFields(serialField("field-1", "yyyyMMdd")));
        doThrow(new IllegalStateException("配置读取失败"))
                .when(fixture.service()).getConfig("custom-form-id", "org");
        assertThrows(IllegalStateException.class,
                () -> fixture.service().saveWithoutLog(fixture.request(), "user", "org"));
        verifyNoInteractions(fixture.generator(), fixture.transactionManager());
    }

    private record SerialSaveFixture(ModuleFormService service, ModuleFormSaveRequest request,
            SerialNumGenerator generator, PlatformTransactionManager transactionManager) {
    }

    @SuppressWarnings("unchecked")
    private SerialSaveFixture serialSaveFixture(SerialNumberField previous, SerialNumberField current) {
        BaseMapper<ModuleForm> formMapper = mock(BaseMapper.class);
        BaseMapper<ModuleField> fieldMapper = mock(BaseMapper.class);
        ModuleFormService service = spy(new ModuleFormService());
        ReflectionTestUtils.setField(service, "moduleFormMapper", formMapper);
        ReflectionTestUtils.setField(service, "moduleFieldMapper", fieldMapper);
        SerialNumGenerator generator = mock(SerialNumGenerator.class);
        PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        ReflectionTestUtils.setField(service, "serialNumGenerator", generator);
        ReflectionTestUtils.setField(service, "transactionManager", transactionManager);
        ModuleForm form = new ModuleForm();
        form.setId("form-row-id");
        form.setFormKey("custom-form-id");
        when(formMapper.selectListByLambda(any())).thenReturn(List.of(form));
        ModuleField storedSerial = new ModuleField();
        storedSerial.setType("SERIAL_NUMBER");
        when(fieldMapper.selectListByLambda(any())).thenReturn(List.of(storedSerial));
        ReflectionTestUtils.setField(service, "extModuleFieldMapper", mock(ExtModuleFieldMapper.class));
        doReturn(formFields(previous), formFields(current)).when(service).getAllFields("form-row-id");
        doNothing().when(service).saveFields(any(), any(), any());
        ModuleFormConfigDTO config = new ModuleFormConfigDTO();
        config.setFields(formFields(current));
        doReturn(config).when(service).getConfig("custom-form-id", "org");
        ModuleFormSaveRequest request = new ModuleFormSaveRequest();
        request.setFormKey("custom-form-id");
        request.setFields(formFields(current));

        return new SerialSaveFixture(service, request, generator, transactionManager);
    }

    @Test
    void datePreviewEndpointWrapsValidDatesAndInvalidFormats() throws Exception {
        ModuleFormController controller = new ModuleFormController();
        ReflectionTestUtils.setField(controller, "moduleFormService", new ModuleFormService());
        var mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new ResultResponseBodyAdvice()).build();

        mvc.perform(get("/module/form/serial-number/date-preview").param("datePattern", "yyyy/MM/dd"))
                .andExpect(status().isOk()).andExpect(content().contentTypeCompatibleWith("application/json"))
                .andExpect(jsonPath("$.data").isString());
        mvc.perform(get("/module/form/serial-number/date-preview").param("datePattern", "YYYYMM"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"data\":null")));
        mvc.perform(get("/module/form/serial-number/date-preview").param("datePattern", "yyyyMMddHHmmss"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"data\":null")));
    }

    @Test
    void multipleCountersAndMissingRulesAreRejected() {
        ModuleFormService service = new ModuleFormService();
        GenericException multiple = assertThrows(GenericException.class,
                () -> service.preCheckForFieldSave("custom-form-id", List.of(serialField("field-1", "yyyyMMdd"),
                        serialField("field-2", "yyyy-MM-dd")), "org"));
        assertTrue(multiple.getMessage().contains("只能配置一个"));
        SerialNumberField missingRules = serialField("field-1", "yyyyMM");
        missingRules.setSerialNumberRules(null);
        assertThrows(GenericException.class,
                () -> service.preCheckForFieldSave("custom-form-id", List.of(missingRules), "org"));
    }

    @Test
    void shouldValidateOptionReferencesAgainstSubmittedFields() {
        ModuleFormService service = new ModuleFormService();
        SelectField source = selectField("source", null);
        SelectField target = selectField("target", "ref");
        target.setRefFormKey("custom-form-id");
        target.setRefId(source.getId());
        List<BaseField> fields = new ArrayList<>(formFields(serialField("serial", "yyyyMMdd")));
        fields.add(target);
        fields.add(source);
        assertDoesNotThrow(() -> service.preCheckForFieldSave("custom-form-id", fields, "org"));

        source.setType("RADIO");
        assertInvalidOptionReference(service, fields);
        source.setType("SELECT");
        source.setOptionSource("ref");
        assertInvalidOptionReference(service, fields);
        fields.remove(source);
        assertInvalidOptionReference(service, fields);

        target.setOptionSource("custom");
        assertDoesNotThrow(() -> service.preCheckForFieldSave("custom-form-id", fields, "org"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldValidateSubFieldOptionReferenceAgainstFormInCurrentOrganization() {
        ModuleFormService service = spy(new ModuleFormService());
        BaseMapper<ModuleForm> forms = mock(BaseMapper.class);
        ReflectionTestUtils.setField(service, "moduleFormMapper", forms);
        ModuleForm form = new ModuleForm();
        form.setId("customer-id");
        form.setFormKey("customer");
        form.setOrganizationId("org");
        when(forms.selectOne(argThat(example -> "org".equals(example.getOrganizationId())
                && "customer".equals(example.getFormKey())))).thenReturn(form);
        doReturn(List.of(selectField("source", "custom"))).when(service).getAllFields(form.getId());

        SelectField target = selectField("target", "ref");
        SubField sub = new SubField();
        sub.setId("sub");
        sub.setType("SUB");
        sub.setName("子表格");
        sub.setSubFields(List.of(target));
        List<BaseField> fields = new ArrayList<>(formFields(serialField("serial", "yyyyMMdd")));
        fields.add(sub);
        assertInvalidOptionReference(service, fields);
        target.setRefFormKey("customer");
        assertInvalidOptionReference(service, fields);
        target.setRefId("other-field");
        assertInvalidOptionReference(service, fields);
        target.setRefId("source");
        assertDoesNotThrow(() -> service.preCheckForFieldSave("custom-form-id", fields, "org"));
        GenericException error = assertThrows(GenericException.class,
                () -> service.preCheckForFieldSave("custom-form-id", fields, "other-org"));
        assertEquals(CrmHttpResultCode.VALIDATE_FAILED, error.getErrorCode());
        target.setRefFormKey("other-form");
        assertInvalidOptionReference(service, fields);
    }

    private static void assertInvalidOptionReference(ModuleFormService service, List<BaseField> fields) {
        GenericException error = assertThrows(GenericException.class,
                () -> service.preCheckForFieldSave("custom-form-id", fields, "org"));
        assertEquals(CrmHttpResultCode.VALIDATE_FAILED, error.getErrorCode());
    }

    private static SelectField selectField(String id, String optionSource) {
        SelectField field = new SelectField();
        field.setId(id);
        field.setName(id);
        field.setType("SELECT");
        field.setOptionSource(optionSource);
        return field;
    }

    @Test
    void expectedPaymentFieldsUseCustomFieldSettings() throws Exception {
        ModuleFormService service = new ModuleFormService();
        String formKey = FormKey.CONTRACT_PAYMENT_PLAN.getKey();
        List<BaseField> fields = new ArrayList<>();
        try (var template = getClass().getResourceAsStream("/form/field.json")) {
            for (var field : JSON.MAPPER.readTree(template).path(formKey)) {
                BaseField config = JSON.parseObject(field.toString(), BaseField.class);
                service.setFieldBusinessParam(config);
                fields.add(config);
            }
        }

        var customFields = fields.stream().filter(field -> field.getBusinessKey() == null).toList();
        assertEquals(List.of("contractPaymentPlanContract", "contractPaymentPlanPlanAmount",
                        "contractPaymentPlanPlanEndTime"),
                customFields.stream().map(BaseField::getInternalKey).toList());
        for (BaseField field : customFields) {
            assertNull(field.getDisabledProps());
            assertEquals("contractPaymentPlanContract".equals(field.getInternalKey()), !field.getRules().isEmpty());
        }
        fields.removeAll(customFields);
        assertDoesNotThrow(() -> service.preCheckForFieldSave(formKey, fields, "org"));
        fields.removeFirst();
        assertThrows(GenericException.class, () -> service.preCheckForFieldSave(formKey, fields, "org"));
    }

    @Test
    void approvalDetailsKeepTheirOwnDataSourceAndFieldOrder() {
        ModuleFormService service = new ModuleFormService();
        FieldSourceServiceProvider provider = mock(FieldSourceServiceProvider.class);
        ReflectionTestUtils.setField(service, "fieldSourceServiceProvider", provider);
        String formKey = FormKey.CONTRACT.getKey();
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("name", "合同");
        detail.put("ModuleFields", List.of(Map.of("fieldId", "name", "fieldValue", List.of("选项")),
                Map.of("fieldId", 42)));
        detail.put("owner", null);
        when(provider.safeGetSimpleById(formKey, "id")).thenReturn(detail);
        when(provider.safeGetFieldsById(formKey, "id")).thenReturn(Map.of("moduleFields",
                List.of(Map.of("fieldId", "ref", "fieldValue", "引用值"))));

        assertEquals(List.of(new BaseModuleFieldValue("name", "合同"),
                        new BaseModuleFieldValue("name", List.of("选项")),
                        new BaseModuleFieldValue("42", null), new BaseModuleFieldValue("owner", null)),
                service.compressResourceDetail(formKey, "id"));
        assertEquals(List.of(new BaseModuleFieldValue("ref", "引用值")),
                service.compressResourceRefDetail(formKey, "id"));
        assertTrue(service.compressResourceDetail(formKey, "missing").isEmpty());
        assertTrue(service.compressResourceRefDetail(formKey, "missing").isEmpty());
    }

    @Test
    void poolImportExcludesOwnerAndSubtableReferencesWhileRegularImportKeepsThem() {
        ModuleFormService service = spy(new ModuleFormService());
        String formKey = FormKey.CLUE.getKey();
        InputField owner = readableInput("负责人");
        owner.setBusinessKey(BusinessModuleField.CLUE_OWNER.getBusinessKey());
        InputField reference = readableInput("单价");
        reference.setResourceFieldId("product");
        SubField sub = new SubField();
        sub.setType("SUB_PRODUCT");
        sub.setName("明细");
        sub.setReadable(true);
        sub.setSubFields(List.of(readableInput("数量"), reference));
        doReturn(List.of(owner, sub)).when(service).getAllFields(formKey, "org");

        assertEquals(List.of(List.of("负责人"), List.of("明细", "数量"), List.of("明细", "单价🔗")),
                service.getCustomImportHeadsNoRef(formKey, "org"));
        assertEquals(List.of(List.of("明细", "数量")), service.getCustomImportHeadsNoRefAndOwner(formKey, "org"));
        assertEquals(List.of(sub), service.getAllCustomImportFieldsNoOwner(formKey, "org"));

        doReturn(List.of(owner)).when(service).getAllFields(formKey, "org");
        assertTrue(service.getCustomImportHeadsNoRefAndOwner(formKey, "org").isEmpty());
        doReturn(List.of()).when(service).getAllFields(formKey, "org");
        assertNull(service.getCustomImportHeadsNoRefAndOwner(formKey, "org"));
    }

    private static InputField readableInput(String name) {
        InputField field = new InputField();
        field.setType("INPUT");
        field.setName(name);
        field.setReadable(true);
        return field;
    }

    @Test
    void followResourceNameFieldsRemainSeparateForImportAndExport() throws Exception {
        ModuleFormService service = spy(new ModuleFormService());

        for (FormKey formKey : List.of(FormKey.FOLLOW_RECORD, FormKey.FOLLOW_PLAN)) {
            List<BaseField> fields = new ArrayList<>();
            try (var template = getClass().getResourceAsStream("/form/field.json")) {
                for (var field : JSON.MAPPER.readTree(template).path(formKey.getKey())) {
                    BaseField config = JSON.parseObject(field.toString(), BaseField.class);
                    service.setFieldBusinessParam(config);
                    fields.add(config);
                }
            }

            List<String> resourceInternalKeys = formKey == FormKey.FOLLOW_RECORD
                    ? List.of("recordCustomer", "recordClue")
                    : List.of("planCustomer", "planClue");
            assertEquals(List.of("customerId", "clueId"),
                    resourceInternalKeys.stream()
                            .map(internalKey -> fieldByInternalKey(fields, internalKey).getBusinessKey()).toList());
            assertEquals(List.of("客户名称", "公司名称"),
                    resourceInternalKeys.stream()
                            .map(internalKey -> fieldByInternalKey(fields, internalKey).getName()).toList());

            doReturn(fields).when(service).getAllFields(formKey.getKey(), "org");
            List<List<String>> importHeads = service.getCustomImportHeadsNoRef(formKey.getKey(), "org");
            assertTrue(importHeads.contains(List.of("客户名称")));
            assertTrue(importHeads.contains(List.of("公司名称")));
            assertTrue(importHeads.stream().flatMap(List::stream).noneMatch("客户名称/公司名称"::equals));
            assertEquals(fields, service.getAllCustomImportFields(formKey.getKey(), "org"));

            List<ExportHeadDTO> exportHeads = List.of(
                    new ExportHeadDTO("customerId", "客户名称", ModuleFormService.EXPORT_SYSTEM_TYPE),
                    new ExportHeadDTO("clueId", "公司名称", ModuleFormService.EXPORT_SYSTEM_TYPE));
            assertEquals(List.of(List.of("客户名称"), List.of("公司名称")),
                    service.getAllExportHeads(exportHeads, formKey.getKey(), "org"));
            assertEquals(List.of("customerId", "clueId"),
                    service.getExportMergeHeads(formKey.getKey(), "org", exportHeads));
        }
    }

    private static BaseField fieldByInternalKey(List<BaseField> fields, String internalKey) {
        return fields.stream().filter(field -> internalKey.equals(field.getInternalKey())).findFirst().orElseThrow();
    }

    @Test
    void validatesStatisticTargetAndRelatedFieldTogether() {
        ModuleFormService service = spy(new ModuleFormService());
        RelatedFormDTO target = new RelatedFormDTO("order", "订单", List.of(new OptionDTO("link", "关联")), null);
        doReturn(List.of(target)).when(service).getRelatedForms("custom-form-id", "org");
        StatisticField field = new StatisticField();
        field.setId("stat");
        field.setType("STATISTIC");
        field.setName("订单数");
        field.setStatisticType("COUNT");
        field.setRelatedFieldId("link");
        List<BaseField> fields = formFields(field);

        for (String key : List.of("", "missing", "contract")) {
            field.setTargetFormId(key);
            GenericException error = assertThrows(GenericException.class,
                    () -> service.preCheckForFieldSave("custom-form-id", fields, "org"));
            assertEquals(CrmHttpResultCode.VALIDATE_FAILED, error.getErrorCode());
            assertTrue(error.getMessage().contains("订单数"));
        }
        field.setTargetFormId("order");
        field.setRelatedFieldId("other");
        GenericException mismatch = assertThrows(GenericException.class,
                () -> service.preCheckForFieldSave("custom-form-id", fields, "org"));
        assertEquals(CrmHttpResultCode.VALIDATE_FAILED, mismatch.getErrorCode());
        field.setRelatedFieldId("link");
        assertDoesNotThrow(() -> service.preCheckForFieldSave("custom-form-id", fields, "org"));
    }

    private static List<BaseField> formFields(BaseField field) {
        InputField name = new InputField();
        name.setType("INPUT");
        name.setInternalKey(BusinessModuleField.CUSTOM_FORM_DATA_NAME.getKey());
        name.setName("名称");
        InputField owner = new InputField();
        owner.setType("INPUT");
        owner.setInternalKey(BusinessModuleField.CUSTOM_FORM_DATA_OWNER.getKey());
        owner.setName("负责人");
        return List.of(name, owner, field);
    }

    private static SerialNumberField serialField(String id, String pattern) {
        SerialNumberField field = new SerialNumberField();
        field.setId(id);
        field.setType("SERIAL_NUMBER");
        field.setName("流水号" + id);
        field.setSerialNumberRules(List.of("Opp", "-", pattern, "-", "6"));
        return field;
    }

    @Test
    @SuppressWarnings("unchecked")
    void deleteFormRemovesFieldPropertiesFieldsBlobAndForm() {
        BaseMapper<ModuleForm> formMapper = mock(BaseMapper.class);
        BaseMapper<ModuleFormBlob> formBlobMapper = mock(BaseMapper.class);
        BaseMapper<ModuleField> fieldMapper = mock(BaseMapper.class);
        ExtModuleFieldMapper extFieldMapper = mock(ExtModuleFieldMapper.class);
        ModuleFormService service = new ModuleFormService();
        ReflectionTestUtils.setField(service, "moduleFormMapper", formMapper);
        ReflectionTestUtils.setField(service, "moduleFormBlobMapper", formBlobMapper);
        ReflectionTestUtils.setField(service, "moduleFieldMapper", fieldMapper);
        ReflectionTestUtils.setField(service, "extModuleFieldMapper", extFieldMapper);

        ModuleForm form = new ModuleForm();
        form.setId("form-row-id");
        ModuleField first = new ModuleField();
        first.setId("field-1");
        ModuleField second = new ModuleField();
        second.setId("field-2");
        when(formMapper.selectListByLambda(any())).thenReturn(List.of(form));
        when(fieldMapper.selectListByLambda(any()))
                .thenReturn(List.of(first, second));

        service.deleteForm("custom-form-id", "org-1");

        verify(extFieldMapper).deletePropByIds(List.of("field-1", "field-2"));
        verify(extFieldMapper).deleteByIds(List.of("field-1", "field-2"));
        verify(formBlobMapper).deleteByPrimaryKey("form-row-id");
        verify(formMapper).deleteByPrimaryKey("form-row-id");
    }
}
