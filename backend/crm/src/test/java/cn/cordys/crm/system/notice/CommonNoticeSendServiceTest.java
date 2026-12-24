package cn.cordys.crm.system.notice;

import cn.cordys.common.dto.condition.FilterCondition;
import cn.cordys.common.util.JSON;
import cn.cordys.common.util.TimeUtils;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.system.domain.MessageTaskConfig;
import cn.cordys.crm.system.dto.message.TriggerTypeConfigDTO;
import cn.cordys.crm.system.mapper.ExtUserMapper;
import cn.cordys.crm.system.notice.common.NoticeSendContext;
import cn.cordys.security.UserDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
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
