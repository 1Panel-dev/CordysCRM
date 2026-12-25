package cn.cordys.crm.follow.service;

import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.common.context.OrganizationContextWebFilter;
import cn.cordys.common.permission.RelatedResourcePermissionService;
import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.Translator;
import cn.cordys.config.OrganizationContextConfig;
import cn.cordys.crm.follow.controller.FollowUpPlanCommentController;
import cn.cordys.crm.follow.controller.FollowUpPlanController;
import cn.cordys.crm.follow.domain.FollowUpPlan;
import cn.cordys.crm.follow.mapper.ExtCommentMapper;
import cn.cordys.crm.follow.mapper.ExtFollowUpPlanMapper;
import cn.cordys.crm.system.service.StatisticFieldService;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.security.SessionUser;
import cn.cordys.security.SessionUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContext;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 用真实的 MVC 语言绑定、消息资源和服务验证操作对象，模拟服务器默认语言为英文。
 */
class FollowUpLogLocaleTest {
    private final FollowUpPlanController plans = new FollowUpPlanController();
    private final FollowUpPlanCommentController comments = new FollowUpPlanCommentController();
    private final LocaleContext previousLocale = LocaleContextHolder.getLocaleContext();
    private final MessageSource previousMessages = (MessageSource) ReflectionTestUtils.getField(
            Translator.class, "messageSource");

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/cordys-crm");
        messages.setDefaultEncoding(StandardCharsets.UTF_8.name());
        messages.setDefaultLocale(Locale.US);
        new Translator().setMessageSource(messages);
        OperationLogContext.putEmptySpan();

        BaseMapper<FollowUpPlan> mapper = mock(BaseMapper.class);
        FollowUpPlan plan = new FollowUpPlan();
        plan.setOrganizationId("org");
        when(mapper.selectByPrimaryKey("plan")).thenReturn(plan);
        FollowUpPlanService planService = new FollowUpPlanService();
        ReflectionTestUtils.setField(planService, "followUpPlanMapper", mapper);
        ReflectionTestUtils.setField(planService, "followUpPlanFieldService", mock(FollowUpPlanFieldService.class));
        ReflectionTestUtils.setField(planService, "statisticFieldService", mock(StatisticFieldService.class));
        ReflectionTestUtils.setField(plans, "followUpPlanService", planService);

        FollowUpPlanCommentService commentService = new FollowUpPlanCommentService();
        ReflectionTestUtils.setField(commentService, "planMapper", mapper);
        ReflectionTestUtils.setField(commentService, "customerMapper", mock(BaseMapper.class));
        ReflectionTestUtils.setField(commentService, "commentMapper", mock(BaseMapper.class));
        ReflectionTestUtils.setField(commentService, "extCommentMapper", mock(ExtCommentMapper.class));
        ReflectionTestUtils.setField(commentService, "extPlanMapper", mock(ExtFollowUpPlanMapper.class));
        ReflectionTestUtils.setField(commentService, "resourcePermissionService",
                mock(ResourcePermissionService.class));
        ReflectionTestUtils.setField(commentService, "relatedResourcePermissionService",
                mock(RelatedResourcePermissionService.class));
        ReflectionTestUtils.setField(comments, "commentService", commentService);
    }

    @AfterEach
    void tearDown() {
        OperationLogContext.clear();
        LocaleContextHolder.setLocaleContext(previousLocale);
        new Translator().setMessageSource(previousMessages);
    }

    @ParameterizedTest
    @CsvSource({
            "MCP, *, zh_CN, 添加评论, 删除跟进计划",
            "MCP, *, en-US, Add comment, Delete follow-up plan",
            "MCP, , zh-CN, 添加评论, 删除跟进计划",
            "MCP, *, , 添加评论, 删除跟进计划",
            "MCP, en-US, zh-CN, Add comment, Delete follow-up plan",
            "MCP, zh-CN, en-US, 添加评论, 删除跟进计划",
            "WEB, en-US, zh-CN, Add comment, Delete follow-up plan"
    })
    void followLogsUseRequestLanguageOrMcpUserPreference(String source, String language, String preference,
            String addComment, String deletePlan) throws Exception {
        SessionUser user = new SessionUser();
        user.setLanguage(preference);
        user.setOrganizationIds(Set.of("org"));
        user.setLastOrganizationId("org");
        var request = get("/").header("X-Request-Source", source);
        if (language != null) {
            request.header(HttpHeaders.ACCEPT_LANGUAGE, language);
        }
        var mvc = MockMvcBuilders.standaloneSetup(plans, comments)
                .addFilters(new OrganizationContextWebFilter())
                .setLocaleResolver(new OrganizationContextConfig().localeResolver())
                .defaultRequest(request)
                .build();
        try (var session = mockStatic(SessionUtils.class); var ids = mockStatic(IDGenerator.class)) {
            session.when(SessionUtils::getUser).thenReturn(user);
            session.when(SessionUtils::getUserId).thenReturn("user");
            ids.when(IDGenerator::nextStr).thenReturn("comment");
            mvc.perform(post("/follow/plan/comment/add").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"resourceId\":\"plan\",\"content\":\"test\"}"))
                    .andExpect(status().isOk());
            assertEquals(addComment, OperationLogContext.getContext().getResourceName());

            mvc.perform(get("/follow/plan/delete/plan")).andExpect(status().isOk());
            assertEquals(deletePlan, OperationLogContext.getContext().getResourceName());
        }
    }
}
