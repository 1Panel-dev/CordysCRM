package cn.cordys.crm.system.notice;

import cn.cordys.common.dto.condition.FilterCondition;
import cn.cordys.common.util.JSON;
import cn.cordys.common.util.ServletUtils;
import cn.cordys.common.util.TimeUtils;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.system.constants.NotificationConstants;
import cn.cordys.crm.system.domain.MessageTask;
import cn.cordys.crm.system.domain.MessageTaskConfig;
import cn.cordys.crm.system.domain.User;
import cn.cordys.crm.system.dto.MessageDetailDTO;
import cn.cordys.crm.system.dto.message.TriggerTypeConfigDTO;
import cn.cordys.crm.system.mapper.ExtUserMapper;
import cn.cordys.crm.system.notice.common.NoticeModel;
import cn.cordys.crm.system.notice.common.NoticeSendContext;
import cn.cordys.crm.system.notice.message.MessageDetailService;
import cn.cordys.crm.system.notice.sender.insite.InSiteNoticeSender;
import cn.cordys.crm.system.notice.sender.mail.MailNoticeSender;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.security.SessionUtils;
import cn.cordys.security.UserDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class CommonNoticeSendServiceTest {

    private MessageSource previousMessageSource;
    private Locale previousLocale;
    private final ExtUserMapper extUserMapper = mock(ExtUserMapper.class);
    private final CommonNoticeSendService service = new CommonNoticeSendService();

    @BeforeEach
    void setUp() {
        previousMessageSource = (MessageSource) ReflectionTestUtils.getField(Translator.class, "messageSource");
        previousLocale = LocaleContextHolder.getLocale();
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/cordys-crm");
        messages.setDefaultEncoding("UTF-8");
        new Translator().setMessageSource(messages);
        LocaleContextHolder.setLocale(Locale.SIMPLIFIED_CHINESE);
        ReflectionTestUtils.setField(service, "extUserMapper", extUserMapper);
    }

    @AfterEach
    void tearDown() {
        new Translator().setMessageSource(previousMessageSource);
        LocaleContextHolder.setLocale(previousLocale);
    }

    @ParameterizedTest
    @CsvSource({"en-US, zh-CN, zh", "zh-CN, en-US, en", "en-US, *, en"})
    @SuppressWarnings("unchecked")
    void approvalTodoUsesEachApproversLanguageForSubjectBodyAndFormName(String submitterLanguage,
            String requestLanguage, String expectedSelf) {
        Locale requestLocale = "*".equals(requestLanguage) ? Locale.SIMPLIFIED_CHINESE
                : Locale.forLanguageTag(requestLanguage);
        LocaleContextHolder.setLocale(requestLocale);
        BaseMapper<MessageTask> tasks = mock(BaseMapper.class);
        BaseMapper<User> users = mock(BaseMapper.class);
        ReflectionTestUtils.setField(service, "messageTaskMapper", tasks);
        ReflectionTestUtils.setField(service, "messageTaskConfigMapper", mock(BaseMapper.class));
        ReflectionTestUtils.setField(service, "userBaseMapper", users);
        MessageTask task = new MessageTask();
        task.setId("todo");
        task.setTaskType(NotificationConstants.Module.APPROVAL);
        task.setEvent(NotificationConstants.Event.APPROVAL_TODO);
        task.setOrganizationId("org");
        task.setScopeId("[\"APPROVER\"]");
        task.setTemplate("[\"APPROVAL_TODO_TEXT\"]");
        task.setReceiveMethod("[\"SYSTEM\"]");
        when(tasks.selectListByLambda(any())).thenReturn(List.of(task));
        User submitter = user("submitter", submitterLanguage);
        when(users.selectByPrimaryKey("submitter")).thenReturn(submitter);
        List<User> approvers = List.of(submitter, user("zh", "zh_CN"), user("en", "en-US"), user("default", null));
        when(extUserMapper.getOrgUserByUserIds(eq("org"), any())).thenReturn(approvers);

        Map<String, String> subjects = new HashMap<>();
        Map<String, String> bodies = new HashMap<>();
        InSiteNoticeSender inSite = new InSiteNoticeSender() {
            @Override
            public void sendAnnouncement(MessageDetailDTO detail, NoticeModel model, String body, String subject) {
                model.getReceivers().forEach(receiver -> {
                    subjects.put(receiver.getUserId(), subject);
                    bodies.put(receiver.getUserId(), body);
                });
            }
        };
        ReflectionTestUtils.setField(inSite, "extUserMapper", extUserMapper);
        ReflectionTestUtils.setField(service, "noticeSendService", new NoticeSendService(
                mock(MailNoticeSender.class), inSite, mock(MessageDetailService.class)));
        NoticeSendContext context = NoticeSendContext.builder()
                .taskType(task.getTaskType())
                .action(task.getEvent())
                .organizationId(task.getOrganizationId())
                .operatorId(submitter.getId())
                .resourceName("Acme")
                .paramMap(Map.of("resourceType", "CUSTOMER", "type", Translator.get("customer")))
                .approverIds(approvers.stream().map(User::getId).toList())
                .excludeSelf(false)
                .eventOnly(true)
                .build();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(HttpHeaders.ACCEPT_LANGUAGE, requestLanguage);
        try (var session = mockStatic(SessionUtils.class); var servlet = mockStatic(ServletUtils.class)) {
            session.when(SessionUtils::getUserId).thenReturn(submitter.getId());
            servlet.when(ServletUtils::getRequest).thenReturn(request);
            service.sendNoticeByConfig(context);
        }

        assertEquals("待办提醒通知", subjects.get("zh"));
        assertEquals("【待审批提醒】submitter 发起了客户单据 Acme ，请您处理审批。", bodies.get("zh"));
        assertEquals(subjects.get("zh"), subjects.get("default"));
        assertEquals(bodies.get("zh"), bodies.get("default"));
        assertEquals("Pending Tasks noticeNotification", subjects.get("en"));
        assertEquals("[Pending Approval] submitter submitted Account document Acme, please process the approval.",
                bodies.get("en"));
        assertEquals(subjects.get(expectedSelf), subjects.get(submitter.getId()));
        assertEquals(bodies.get(expectedSelf), bodies.get(submitter.getId()));
        assertEquals(requestLocale, LocaleContextHolder.getLocale());
    }

    private User user(String id, String language) {
        User user = new User();
        user.setId(id);
        user.setName(id);
        user.setLanguage(language);
        return user;
    }

    @Test
    void updateTimeFieldLabelAndValue() {
        long timestamp = 1735000000000L;
        Map<String, Object> params = buildParams("updateTime", timestamp);

        assertEquals("更新时间", params.get("fieldId"));
        assertEquals(TimeUtils.getDateTimeStr(timestamp), params.get("fieldValue"));
    }

    @Test
    void createTimeFieldLabelAndValue() {
        long timestamp = 1735000000000L;
        Map<String, Object> params = buildParams("createTime", timestamp);

        assertEquals("创建时间", params.get("fieldId"));
        assertEquals(TimeUtils.getDateTimeStr(timestamp), params.get("fieldValue"));
    }

    @Test
    void updateUserFieldLabelAndUserName() {
        UserDTO user = new UserDTO();
        user.setName("张三");
        when(extUserMapper.selectByPhoneOrEmail("user-1")).thenReturn(user);

        Map<String, Object> params = buildParams("updateUser", "user-1");

        assertEquals("更新人", params.get("fieldId"));
        assertEquals("张三", params.get("fieldValue"));
    }

    @Test
    void createUserFieldLabelAndUserName() {
        UserDTO user = new UserDTO();
        user.setName("李四");
        when(extUserMapper.selectByPhoneOrEmail("user-2")).thenReturn(user);

        Map<String, Object> params = buildParams("createUser", "user-2");

        assertEquals("创建人", params.get("fieldId"));
        assertEquals("李四", params.get("fieldValue"));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> buildParams(String fieldId, Object value) {
        FilterCondition condition = new FilterCondition();
        condition.setName(fieldId);
        condition.setOperator("NOT_EMPTY");
        TriggerTypeConfigDTO config = new TriggerTypeConfigDTO();
        config.setFieldTypeConfig(List.of(condition));
        MessageTaskConfig taskConfig = new MessageTaskConfig();
        taskConfig.setTriggerType("FIELD");
        taskConfig.setValue(JSON.toJSONString(config));
        NoticeSendContext context = NoticeSendContext.builder()
                .taskType("CUSTOMER")
                .organizationId("org")
                .newValues(Map.of(fieldId, value))
                .build();
        return ReflectionTestUtils.invokeMethod(service, "buildFieldTriggerParams", taskConfig, context);
    }
}
