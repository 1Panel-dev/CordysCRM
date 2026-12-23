package cn.cordys.crm.system.service;

import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.uid.impl.DefaultUidGenerator;
import cn.cordys.common.uid.worker.WorkerIdAssigner;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.form.domain.CustomForm;
import cn.cordys.crm.system.domain.MessageTask;
import cn.cordys.crm.system.domain.MessageTaskConfig;
import cn.cordys.crm.system.dto.message.MessageUpdateRequest;
import cn.cordys.crm.system.mapper.ExtMessageTaskMapper;
import cn.cordys.mybatis.BaseMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.ApplicationContext;
import org.springframework.context.MessageSource;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class MessageTaskFormValidationTest {
    private final MessageNotificationService service = new MessageNotificationService();
    private final BaseMapper<MessageTask> tasks = mock(BaseMapper.class);
    private final BaseMapper<MessageTaskConfig> configs = mock(BaseMapper.class);
    private final BaseMapper<CustomForm> forms = mock(BaseMapper.class);
    private final ExtMessageTaskMapper positions = mock(ExtMessageTaskMapper.class);
    private ApplicationContext previousContext;
    private MessageSource previousMessageSource;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "messageTaskMapper", tasks);
        ReflectionTestUtils.setField(service, "messageTaskConfigMapper", configs);
        ReflectionTestUtils.setField(service, "customFormMapper", forms);
        ReflectionTestUtils.setField(service, "extMessageTaskMapper", positions);
        previousContext = (ApplicationContext) ReflectionTestUtils.getField(CommonBeanFactory.class, "context");
        previousMessageSource = (MessageSource) ReflectionTestUtils.getField(Translator.class, "messageSource");
        new Translator().setMessageSource(new StaticMessageSource());
        DefaultUidGenerator generator = new DefaultUidGenerator();
        ReflectionTestUtils.setField(generator, "workerIdAssigner", (WorkerIdAssigner) () -> 1L);
        generator.init();
        ApplicationContext context = mock(ApplicationContext.class);
        when(context.getBean(DefaultUidGenerator.class)).thenReturn(generator);
        new CommonBeanFactory().setApplicationContext(context);
        OperationLogContext.putEmptySpan();
    }

    @AfterEach
    void tearDown() {
        OperationLogContext.clear();
        new CommonBeanFactory().setApplicationContext(previousContext);
        new Translator().setMessageSource(previousMessageSource);
    }

    @ParameterizedTest
    @CsvSource({"SYSTEM,CONTRACT,CUSTOMER_CONTACT", "SYSTEM,FOLLOW_UP,FOLLOW_UP", "SYSTEM,UNKNOWN,UNKNOWN",
            "SYSTEM,,ORDER", "CUSTOM,missing,missing", "CUSTOM,foreign,foreign", "CUSTOM,other,form",
            "CUSTOM,CUSTOM_FORM,", "UNKNOWN,ORDER,ORDER"})
    void invalidCategoryFailsBeforeNameCheckOrInsert(String type, String taskType, String formType) {
        stubForm("foreign", "anotherOrg");
        stubForm("form", "org");
        GenericException error = assertThrows(GenericException.class,
                () -> service.add(request(type, taskType, formType), "user", "org"));
        assertEquals(CrmHttpResultCode.VALIDATE_FAILED, error.getErrorCode());
        assertEquals(Map.of("formType", Translator.get("module.form.illegal")), error.getMessageDetail());
        verifyNoInteractions(tasks, configs, positions);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CUSTOM_FORM", "form"})
    void customTaskUsesTheSameFormForNameCheckPositionAndInsert(String taskType) {
        stubForm("form", "org");
        when(positions.selectNextPos("org", "form")).thenReturn(4L);
        service.add(request("CUSTOM", taskType, "form"), "user", "org");
        verify(tasks).selectListByLambda(argThat(query -> query.getParams().containsValue("form")));
        verify(tasks).insert(argThat(task -> "form".equals(task.getTaskType())
                && "form".equals(task.getFormType()) && task.getPos() == 5L));
    }

    @ParameterizedTest
    @CsvSource({"CLUE,CLUE", "CUSTOMER,CUSTOMER", "CUSTOMER,CUSTOMER_CONTACT", "OPPORTUNITY,OPPORTUNITY",
            "OPPORTUNITY,OPPORTUNITY_QUOTATION", "CONTRACT,CONTRACT", "CONTRACT,CONTRACT_PAYMENT",
            "CONTRACT,CONTRACT_RECORD", "CONTRACT,CONTRACT_INVOICE", "ORDER,ORDER", "APPROVAL,APPROVAL",
            "FOLLOW_UP,FOLLOW_UP_RECORD", "FOLLOW_UP,FOLLOW_UP_PLAN"})
    void editingSystemTasksCanFillMissingLegacySubcategory(String taskType, String formType) {
        stubTask("SYSTEM", taskType, null);
        service.update(request("SYSTEM", taskType, formType), "user", "org");
        verify(tasks).update(argThat(task -> taskType.equals(task.getTaskType()) && formType.equals(task.getFormType())));
        verifyNoInteractions(forms);
    }

    @ParameterizedTest
    @CsvSource({"CUSTOM,CUSTOM_FORM,form", ",,"})
    void quickEditUsesStoredCustomFormId(String type, String taskType, String formType) {
        stubTask("CUSTOM", "form", "form");
        stubForm("form", "org");
        service.update(request(type, taskType, formType), "user", "org");
        verify(tasks).selectListByLambda(argThat(query -> query.getParams().containsValue("form")));
        verify(tasks).update(argThat(task -> "form".equals(task.getTaskType()) && "form".equals(task.getFormType())));
    }

    @Test
    void editingRequiresATaskInTheCurrentOrganization() {
        MessageUpdateRequest request = request("SYSTEM", "ORDER", "ORDER");
        GenericException missing = assertThrows(GenericException.class,
                () -> service.update(request, "user", "org"));
        assertEquals(CrmHttpResultCode.NOT_FOUND, missing.getErrorCode());
        stubTask("SYSTEM", "ORDER", "ORDER");
        GenericException foreign = assertThrows(GenericException.class,
                () -> service.update(request, "user", "anotherOrg"));
        assertEquals(CrmHttpResultCode.NOT_FOUND, foreign.getErrorCode());
        verify(tasks, never()).update(any());
        verifyNoInteractions(forms, configs);
    }

    @Test
    void editingCannotChangeAnExistingSystemSubcategory() {
        stubTask("SYSTEM", "CUSTOMER", "CUSTOMER_CONTACT");
        GenericException error = assertThrows(GenericException.class,
                () -> service.update(request("SYSTEM", "CUSTOMER", "CUSTOMER"), "user", "org"));
        assertEquals(CrmHttpResultCode.VALIDATE_FAILED, error.getErrorCode());
        verify(tasks, never()).update(any());
        verifyNoInteractions(configs);
    }

    @Test
    void editingRechecksStoredCustomFormOwnership() {
        stubTask("CUSTOM", "form", "form");
        stubForm("form", "anotherOrg");
        GenericException error = assertThrows(GenericException.class,
                () -> service.update(request(null, null, null), "user", "org"));
        assertEquals(CrmHttpResultCode.VALIDATE_FAILED, error.getErrorCode());
        verify(tasks, never()).update(any());
        verifyNoInteractions(configs);
    }

    @ParameterizedTest
    @CsvSource({"CUSTOM,other,other", "CUSTOM,CUSTOM_FORM,other", "SYSTEM,ORDER,ORDER", "CUSTOM,form,foreign"})
    void editingCannotReassignCategory(String type, String taskType, String formType) {
        stubTask("CUSTOM", "form", "form");
        stubForm("other", "org");
        GenericException error = assertThrows(GenericException.class,
                () -> service.update(request(type, taskType, formType), "user", "org"));
        assertEquals(CrmHttpResultCode.VALIDATE_FAILED, error.getErrorCode());
        verify(tasks, never()).update(any());
        verifyNoInteractions(configs);
    }

    private MessageUpdateRequest request(String type, String taskType, String formType) {
        MessageUpdateRequest request = new MessageUpdateRequest();
        request.setId("task");
        request.setName("场景");
        request.setType(type);
        request.setTaskType(taskType);
        request.setFormType(formType);
        return request;
    }

    private void stubForm(String id, String orgId) {
        CustomForm form = new CustomForm();
        form.setId(id);
        form.setOrganizationId(orgId);
        when(forms.selectByPrimaryKey(id)).thenReturn(form);
    }

    private void stubTask(String type, String taskType, String formType) {
        MessageTask task = new MessageTask();
        task.setId("task");
        task.setType(type);
        task.setOrganizationId("org");
        task.setTaskType(taskType);
        task.setFormType(formType);
        when(tasks.selectByPrimaryKey("task")).thenReturn(task);
        when(configs.selectListByLambda(any())).thenReturn(List.of(new MessageTaskConfig()));
    }
}
