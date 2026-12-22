package cn.cordys.crm.approval.controller;

import cn.cordys.common.constants.FormKey;
import cn.cordys.common.response.handler.RestControllerExceptionHandler;
import cn.cordys.common.response.handler.ResultResponseBodyAdvice;
import cn.cordys.common.util.Translator;
import cn.cordys.common.validation.ValidFormKey;
import cn.cordys.config.I18nConfig;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.approval.domain.ApprovalFlow;
import cn.cordys.crm.approval.dto.ApprovalResourceState;
import cn.cordys.crm.approval.mapper.ExtApprovalInstanceMapper;
import cn.cordys.crm.approval.service.ApprovalFlowService;
import cn.cordys.crm.approval.service.ApprovalResourceService;
import cn.cordys.crm.form.domain.CustomForm;
import cn.cordys.crm.system.service.ModuleFormService;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.security.SessionUser;
import cn.cordys.security.SessionUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockMakers;
import org.mockito.MockedStatic;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ApprovalFormKeyValidationTest {

    private static final String STATUS_PERMISSION_SETTING = "/approval-flow/status-permission/setting/{formType}";

    private final ApprovalResourceController resources = new ApprovalResourceController();
    private final ApprovalFlowService flowService = mock(ApprovalFlowService.class);
    private final ApprovalResourceService resourceService = mock(ApprovalResourceService.class);
    @SuppressWarnings("unchecked")
    private final BaseMapper<CustomForm> customFormMapper = mock(BaseMapper.class);
    private final AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
    private final MessageSource previousMessageSource =
            (MessageSource) ReflectionTestUtils.getField(Translator.class, "messageSource");
    private final MockedStatic<SessionUtils> session =
            mockStatic(SessionUtils.class, withSettings().mockMaker(MockMakers.INLINE));
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        SessionUser user = new SessionUser();
        user.setId("user-1");
        user.setOrganizationIds(Set.of("org-1"));
        session.when(SessionUtils::getUser).thenReturn(user);
        session.when(SessionUtils::getUserId).thenReturn(user.getId());
        OrganizationContext.setOrganizationId("org-1");

        ModuleFormService moduleFormService = new ModuleFormService();
        ReflectionTestUtils.setField(moduleFormService, "customFormMapper", customFormMapper);
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/cordys-crm");
        messages.setDefaultEncoding("UTF-8");
        context.getBeanFactory().registerSingleton("messageSource", messages);
        context.getBeanFactory().registerSingleton("moduleFormService", moduleFormService);
        context.register(I18nConfig.class);
        context.refresh();

        ReflectionTestUtils.setField(resources, "approvalResourceService", resourceService);
        ApprovalFlowController flows = new ApprovalFlowController();
        ReflectionTestUtils.setField(flows, "approvalFlowService", flowService);
        mvc = MockMvcBuilders.standaloneSetup(resources, flows)
                .setValidator(context.getBean(LocalValidatorFactoryBean.class))
                .setControllerAdvice(new ResultResponseBodyAdvice(), new RestControllerExceptionHandler())
                .defaultRequest(post("/").contentType(MediaType.APPLICATION_JSON).locale(Locale.SIMPLIFIED_CHINESE))
                .build();
    }

    @AfterEach
    void tearDown() {
        session.close();
        OrganizationContext.clear();
        context.close();
        new Translator().setMessageSource(previousMessageSource);
    }

    private record FormRequest(@ValidFormKey String formKey) {
    }

    @Test
    void defaultAnnotationAcceptsAllStandardKeysAndLocalCustomForms() {
        var validator = context.getBean(LocalValidatorFactoryBean.class);
        for (String key : FormKey.allKeys()) {
            assertTrue(validator.validate(new FormRequest(key)).isEmpty(), key);
        }
        assertFalse(validator.validate(new FormRequest("PRODUCT")).isEmpty());
        verifyNoInteractions(customFormMapper);

        CustomForm form = new CustomForm();
        form.setOrganizationId("org-1");
        when(customFormMapper.selectByPrimaryKey("custom-a")).thenReturn(form);
        assertTrue(validator.validate(new FormRequest("custom-a")).isEmpty());
        assertFalse(validator.validate(new FormRequest("unknown")).isEmpty());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            /approval-flow/add            | formType | {"name":"test","formType":"%s"}
            /approval-resource/push       | formKey  | {"resourceId":"r1","formKey":"%s"}
            /approval-resource/batch/push | formKey  | {"resourceIds":["r1","r2"],"formKey":"%s"}
            /approval-resource/revoke     | formKey  | {"resourceId":"r1","formKey":"%s"}
            """)
    void validatesFormBeforeCallingService(String path, String field, String body) throws Exception {
        CustomForm other = new CustomForm();
        other.setOrganizationId("org-2");
        when(customFormMapper.selectByPrimaryKey("other-form")).thenReturn(other);
        for (String key : List.of("unknown", "product", "CONTRACT", "customForm", "other-form")) {
            mvc.perform(post(path).content(body.formatted(key)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(100400))
                    .andExpect(jsonPath("$.messageDetail." + field).value("非法的表单标识"));
        }
        mvc.perform(post(path).content(body.formatted(" ")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.messageDetail." + field).exists());
        verifyNoInteractions(resourceService, flowService);

        CustomForm own = new CustomForm();
        own.setOrganizationId("org-1");
        when(customFormMapper.selectByPrimaryKey("custom-a")).thenReturn(own);
        mvc.perform(post(path).content(body.formatted("custom-a"))).andExpect(status().isOk());
        verify(customFormMapper).selectByPrimaryKey("custom-a");
    }

    @Test
    void validatesStatusPermissionFormTypeBeforeCallingService() throws Exception {
        CustomForm other = new CustomForm();
        other.setOrganizationId("org-2");
        when(customFormMapper.selectByPrimaryKey("other-form")).thenReturn(other);
        for (String key : List.of("product", "contact", "CONTRACT", "unknown", "customForm", "other-form")) {
            mvc.perform(get(STATUS_PERMISSION_SETTING, key))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(100400))
                    .andExpect(jsonPath("$.messageDetail.formType").value("非法的表单标识"));
        }
        mvc.perform(get(STATUS_PERMISSION_SETTING, " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.messageDetail.formType").exists());
        verifyNoInteractions(flowService);

        CustomForm own = new CustomForm();
        own.setOrganizationId("org-1");
        when(customFormMapper.selectByPrimaryKey("custom-a")).thenReturn(own);
        mvc.perform(get(STATUS_PERMISSION_SETTING, "custom-a")).andExpect(status().isOk());
        verify(flowService).getStatusPermissionsByFormType("custom-a", "org-1");
    }

    @Test
    void acceptsStandardFormsWithoutQueryingCustomForms() throws Exception {
        for (String key : List.of("clue", "customer", "opportunity", "quotation", "contract", "invoice", "order")) {
            mvc.perform(post("/approval-resource/push").content("""
                    {"resourceId":"r1","formKey":"%s"}
                    """.formatted(key))).andExpect(status().isOk());
            mvc.perform(get(STATUS_PERMISSION_SETTING, key)).andExpect(status().isOk());
            verify(flowService).getStatusPermissionsByFormType(key, "org-1");
        }
        verifyNoInteractions(customFormMapper);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            /approval-resource/push       | {"formKey":"order","resourceId":"r1"}
            /approval-resource/batch/push | {"formKey":"order","resourceIds":["r1","r2"]}
            """)
    void pushReturnsForbiddenForUnrelatedUser(String path, String body) throws Exception {
        ApprovalResourceService service = new ApprovalResourceService();
        ExtApprovalInstanceMapper mapper = mock(ExtApprovalInstanceMapper.class);
        ReflectionTestUtils.setField(service, "extApprovalInstanceMapper", mapper);
        ReflectionTestUtils.setField(service, "approvalFlowService", flowService);
        ReflectionTestUtils.setField(resources, "approvalResourceService", service);
        ApprovalFlow flow = new ApprovalFlow();
        flow.setCreateExecute(true);
        when(flowService.getEnabledFlow("order", "org-1")).thenReturn(flow);
        ApprovalResourceState order = new ApprovalResourceState();
        order.setCreateUser("user-2");
        order.setOwner("user-3");
        order.setApprovalStatus("PENDING");
        when(mapper.selectResourceForUpdate("sales_order", "r1", "org-1", "order")).thenReturn(order);

        mvc.perform(post(path).content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(100403))
                .andExpect(jsonPath("$.messageDetail").value("没有操作权限"));
    }

    @Test
    void keepsForbiddenOrganizationResponse() throws Exception {
        OrganizationContext.setOrganizationId("org-2");
        mvc.perform(post("/approval-resource/push").content("""
                {"resourceId":"r1","formKey":"custom-a"}
                """)).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(100403));
        mvc.perform(get(STATUS_PERMISSION_SETTING, "custom-a"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(100403));
        verifyNoInteractions(resourceService, flowService, customFormMapper);
    }
}
