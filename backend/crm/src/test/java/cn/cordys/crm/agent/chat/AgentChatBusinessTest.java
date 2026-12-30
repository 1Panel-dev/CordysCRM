package cn.cordys.crm.agent.chat;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.client.AgentRunResult;
import cn.cordys.crm.agent.dto.AgentChatContext;
import cn.cordys.crm.agent.dto.AgentChatContext.Condition;
import cn.cordys.crm.agent.dto.AgentChatContext.ListFilter;
import cn.cordys.crm.agent.dto.AgentChatRequest;
import cn.cordys.crm.agent.dto.AgentConfirmRequest;
import cn.cordys.crm.agent.dto.AgentMessageContentPart;
import cn.cordys.crm.agent.dto.AgentRunCreateRequest;
import cn.cordys.crm.system.domain.Attachment;
import cn.cordys.crm.system.dto.response.UserViewListResponse;
import cn.cordys.crm.system.service.UserViewService;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentChatBusinessTest {

    private static final AgentChatContext.Reference CUSTOMER =
            new AgentChatContext.Reference("customer", "id-8", "测试客户");
    private static final AgentChatContext CONTEXT = new AgentChatContext(
            "customer", CUSTOMER, null, "本周", List.of(CUSTOMER), null, null, null);

    @Test
    void validatedFilterValueIsIndependentOfTheOriginalMutableList() {
        var values = new ArrayList<>(List.of("原始筛选值"));
        var condition = new Condition("等级", "IN", values);
        values.clear();
        assertEquals(List.of("原始筛选值"), condition.value());
    }

    @Test
    void onlyOptedInRunsSendRichAnswer() {
        var legacy = JSON.parseObject("{}", AgentChatRequest.class);
        assertFalse(legacy.isRichAnswer());
        var run = AgentRunCreateRequest.builder().message("查看").build();
        assertFalse(AgentRunResult.eventData(JSON.toJSONString(run)).containsKey("richAnswer"));
        var request = JSON.parseObject("{\"richAnswer\":true}", AgentChatRequest.class);
        var rich = run.toBuilder().richAnswer(request.isRichAnswer()).build();
        assertEquals(true, AgentRunResult.eventData(JSON.toJSONString(rich)).get("richAnswer"));
    }

    @Test
    void answersPreserveMultiSelectLabelsAndRequireAnEmptyObjectForConfirmOrCancel() {
        var request = JSON.parseObject("""
                {"outcome":"ANSWERED","answers":{"名称":"示例客户","分类":["零售, 贸易","科技"]}}
                """, AgentConfirmRequest.class);
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            assertTrue(validator.validate(request).isEmpty());
            assertEquals(List.of("零售, 贸易", "科技"), request.getAnswers().get("分类"));
            assertEquals(request, JSON.parseObject(JSON.toJSONString(request), AgentConfirmRequest.class));
            assertFalse(JSON.toJSONString(request).contains("answerFormatValid"));
            assertFalse(request.toString().contains("示例客户"));

            for (var outcome : List.of(AgentConfirmRequest.Outcome.CONFIRMED, AgentConfirmRequest.Outcome.CANCELLED)) {
                request.setOutcome(outcome);
                request.setAnswers(Map.of("名称", "示例客户"));
                assertFalse(validator.validate(request).isEmpty());
                request.setAnswers(Map.of());
                assertTrue(validator.validate(request).isEmpty());
            }
        }
    }

    @Test
    void answersRejectMissingFieldsInvalidTypesAndDuplicateChoices() {
        var request = new AgentConfirmRequest();
        request.setOutcome(AgentConfirmRequest.Outcome.ANSWERED);
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            assertFalse(validator.validate(request).isEmpty());
            for (var invalid : List.<Map<String, Object>>of(Map.of(), Map.of("  ", "值"),
                    Map.of("1", "a", "2", "b", "3", "c", "4", "d", "5", "e"),
                    Collections.singletonMap("字段", null))) {
                request.setAnswers(invalid);
                assertFalse(validator.validate(request).isEmpty());
            }
            for (Object invalid : List.of(true, 1, "  ", "字".repeat(2001), Map.of("字段", "值"), List.of(),
                    List.of("零售", 1), List.of(" "), List.of("零售", "零售"), List.of(List.of("零售")))) {
                request.setAnswers(Map.of("字段", invalid));
                assertFalse(validator.validate(request).isEmpty());
            }
        }
    }

    @Test
    void userHistoryPreservesPageAndReferencesSeparatelyFromText() {
        Function<String, Attachment> lookup = id -> {
            throw new AssertionError(id);
        };
        var plain = AgentAttachmentContent.history("查看", null, null, null, lookup);
        assertEquals(1, plain.size());
        assertFalse(JSON.toJSONString(plain).contains("context"));

        var parts = AgentAttachmentContent.history("查看", null, null, CONTEXT, lookup);
        var history = JSON.parseArray(JSON.toJSONString(parts), AgentMessageContentPart.class);
        assertEquals(2, history.size());
        assertEquals(plain.getFirst(), history.getFirst());
        assertEquals("context", history.getLast().getType());
        assertEquals(CONTEXT, history.getLast().getContext());
        assertFalse(parts.toString().contains(CUSTOMER.name()));
    }

    @Test
    void listViewAndKeywordReachRunWithoutChangingLegacyContext() {
        var legacy = AgentRunResult.eventData(JSON.toJSONString(CONTEXT));
        assertFalse(legacy.containsKey("viewId"));
        assertFalse(legacy.containsKey("keyword"));
        assertFalse(legacy.containsKey("listFilter"));

        var request = JSON.parseObject("""
                {"message":"一般客户有哪些","context":{"page":"customer","viewId":"SELF","keyword":"示例","filters":"我的客户"}}
                """, AgentChatRequest.class);
        var expected = new AgentChatContext("customer", null, null, "我的客户", null, "SELF", "示例", null);
        assertEquals(expected, request.getContext());
        var run = AgentRunCreateRequest.builder().message(request.getMessage()).context(request.getContext()).build();
        var payload = AgentRunResult.eventData(JSON.toJSONString(run));
        assertEquals("一般客户有哪些", payload.get("message"));
        assertEquals(AgentRunResult.eventData(JSON.toJSONString(expected)), payload.get("context"));
    }

    @Test
    void listFiltersPreserveGroupsAndScalarsWithoutAllowingRecordObjects() {
        var request = JSON.parseObject("""
                {"message":"查询","context":{"page":"customer","viewId":"SELF","listFilter":{
                  "all":[{"name":"等级","operator":"IN","value":["普通",2,true]}],
                  "any":[{"name":"行业","operator":"EMPTY","value":null}],
                  "incomplete":false
                }}}
                """, AgentChatRequest.class);
        var expected = new ListFilter(List.of(new Condition("等级", "IN", List.of("普通", 2, true))), null,
                List.of(new Condition("行业", "EMPTY", null)), false);
        assertEquals(expected, request.getContext().listFilter());
        var encoded = JSON.toJSONString(request.getContext());
        assertFalse(encoded.contains("null"));
        assertFalse(encoded.contains("listScopeValid"));
        assertEquals(request.getContext(), JSON.parseObject(encoded, AgentChatContext.class));
        for (String invalid : List.of(
                "{\"extra\":1}", "{\"incomplete\":\"true\"}", "{\"all\":{}}",
                "{\"all\":[{\"name\":2,\"operator\":\"IN\"}]}",
                "{\"all\":[{\"name\":\"等级\",\"operator\":\"IN\",\"extra\":true}]}",
                "{\"any\":[{\"name\":\"等级\",\"operator\":\"IN\",\"value\":{\"id\":1}}]}",
                "{\"any\":[{\"name\":\"等级\",\"operator\":\"IN\",\"value\":[[1]]}]}",
                "{\"all\":[{\"name\":\"等级\",\"operator\":\"IN\",\"value\":[null]}]}")) {
            assertThrows(RuntimeException.class, () -> JSON.parseObject(invalid, ListFilter.class));
        }
    }

    @Test
    void listFilterKeepsExplicitEmptyGroupsAndOmitsAbsentOrNullGroups() {
        var filter = JSON.parseObject("""
                {"and":[],"any":null}
                """, ListFilter.class);
        assertEquals(new ListFilter(null, List.of(), null, null), filter);
        assertEquals(Map.of("and", List.of()), JSON.parseToMap(JSON.toJSONString(filter)));
    }

    @Test
    void advancedAndStaysSeparateFromHeaderFiltersAndCannotMixWithOr() {
        var source = """
                {"page":"customer","listFilter":{
                  "all":[{"name":"等级","operator":"IN","value":["普通"]}],
                  "and":[{"name":"owner","operator":"IN","value":["CURRENT_USER"]}],"any":[]
                }}
                """;
        var context = JSON.parseObject(source, AgentChatContext.class);
        assertEquals(List.of(new Condition("等级", "IN", List.of("普通"))), context.listFilter().all());
        assertEquals(List.of(new Condition("owner", "IN", List.of("CURRENT_USER"))), context.listFilter().and());
        assertEquals(context, JSON.parseObject(JSON.toJSONString(context), AgentChatContext.class));
        assertThrows(RuntimeException.class, () -> JSON.parseObject("""
                {"and":[{"name":"等级","operator":"EMPTY"}],"any":[{"name":"行业","operator":"NOT_EMPTY"}]}
                """, ListFilter.class));
    }

    @Test
    void listFiltersAreBoundedAndRestrictedToListPages() {
        var condition = new Condition("字".repeat(255), "A".repeat(32), Collections.nCopies(100, "字".repeat(1000)));
        var filter = new ListFilter(Collections.nCopies(50, condition), null, List.of(condition), true);
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            var chat = new AgentChatRequest();
            chat.setMessage("查询");
            chat.setContext(new AgentChatContext("customer", null, null, null, null, null, null, filter));
            assertTrue(validator.validate(chat).isEmpty());
            for (var invalid : List.of(
                    new AgentChatContext("customer", CUSTOMER, null, null, null, null, null, filter),
                    new AgentChatContext("dashboard", null, null, null, null, null, null, filter),
                    new AgentChatContext(null, null, null, null, null, null, null, filter))) {
                chat.setContext(invalid);
                assertFalse(validator.validate(chat).isEmpty());
            }
            assertFalse(validator.validate(new ListFilter(null, null, Collections.nCopies(51, condition), false))
                    .isEmpty());
            assertFalse(validator.validate(new ListFilter(null, Collections.nCopies(51, condition), null, false)).isEmpty());
            for (var invalid : List.of(new Condition(" ", "IN", 1), new Condition("字".repeat(256), "IN", 1),
                    new Condition("等级", "invalid", 1), new Condition("等级", "A".repeat(33), 1))) {
                chat.setContext(new AgentChatContext("customer", null, null, null, null, null, null,
                        new ListFilter(List.of(invalid), null, null, null)));
                assertFalse(validator.validate(chat).isEmpty());
            }
        }
        assertThrows(IllegalArgumentException.class, () -> new Condition("等级", "IN", Collections.nCopies(101, 1)));
        assertThrows(IllegalArgumentException.class, () -> new Condition("等级", "IN", List.of("字".repeat(1001))));
        assertThrows(IllegalArgumentException.class, () -> new Condition("等级", "IN", "字".repeat(1001)));
    }

    @Test
    void conditionValuesMustRemainRepresentableByTheAgent() {
        var valid = new ListFilter(null, null, List.of(new Condition("行业", "NOT_EMPTY", null),
                new Condition("编号", "IN", List.of(0, -0.5, false, 9_007_199_254_740_991L, "9007199254740992"))), null);
        var decoded = JSON.parseObject(JSON.toJSONString(valid), ListFilter.class);
        assertEquals(JSON.toJSONString(valid), JSON.toJSONString(decoded));
        assertThrows(IllegalArgumentException.class, () -> new Condition("等级", "IN", null));
        for (Object invalid : List.of("", "  ", List.of(), List.of(" "), Double.NaN, Double.POSITIVE_INFINITY,
                9_007_199_254_740_992L, List.of(-9_007_199_254_740_992L))) {
            assertThrows(IllegalArgumentException.class, () -> new Condition("等级", "IN", invalid));
        }
    }

    @Test
    void listViewRequiresEnabledViewForCurrentUserOrganizationAndModule() {
        var view = new UserViewListResponse();
        view.setId("view-1");
        view.setEnable(true);
        var views = new UserViewService() {
            @Override
            public List<UserViewListResponse> list(String resourceType, String userId, String orgId) {
                return "CUSTOMER".equals(resourceType) && "user".equals(userId) && "org".equals(orgId)
                        ? List.of(view) : List.of();
            }
        };
        AgentChatRequestFactory.validatePageView(CONTEXT, "user", "org", null);
        for (String viewId : List.of("ALL", "SELF", "DEPARTMENT")) {
            AgentChatRequestFactory.validatePageView(
                    new AgentChatContext("customer", null, null, null, null, viewId, null, null),
                    "user", "org", null);
        }
        var context = new AgentChatContext("customer", null, null, null, null, "view-1", "示例", null);
        AgentChatRequestFactory.validatePageView(context, "user", "org", views);
        assertThrows(GenericException.class, () -> AgentChatRequestFactory.validatePageView(context, "other", "org", views));
        assertThrows(GenericException.class, () -> AgentChatRequestFactory.validatePageView(context, "user", "other", views));
        for (var invalid : List.of(
                new AgentChatContext("contact", null, null, null, null, "view-1", null, null),
                new AgentChatContext("customer", null, null, null, null, "deleted", null, null),
                new AgentChatContext("customer", CUSTOMER, null, null, null, "SELF", null, null),
                new AgentChatContext("dashboard", null, null, null, null, "SELF", null, null),
                new AgentChatContext(null, null, null, null, null, "SELF", null, null))) {
            var error = assertThrows(GenericException.class,
                    () -> AgentChatRequestFactory.validatePageView(invalid, "user", "org", views));
            assertTrue(error.getMessage().contains("刷新页面或移除页面上下文"));
        }
        view.setEnable(false);
        assertThrows(GenericException.class, () -> AgentChatRequestFactory.validatePageView(context, "user", "org", views));
    }

    @Test
    void contextIsOptionalBoundedAndNeverSharedWithExternalMcp() {
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            Validator validator = factory.getValidator();
            AgentChatRequest chat = new AgentChatRequest();
            chat.setPicIds(List.of("picture"));
            assertTrue(validator.validate(chat).isEmpty());
            chat.setMessage("查看");
            chat.setContext(CONTEXT);
            assertTrue(validator.validate(chat).isEmpty());
            chat.setMcpIds(List.of("external"));
            assertFalse(validator.validate(chat).isEmpty());
            chat.setMcpIds(List.of());
            for (String type : List.of("lead", "clue")) {
                var lead = new AgentChatContext.Reference(type, "lead-1", "测试线索");
                var context = new AgentChatContext(type, lead, List.of(lead), null, List.of(lead), null, null, null);
                chat.setContext(context);
                assertTrue(validator.validate(chat).isEmpty());
                assertEquals(context, JSON.parseObject(JSON.toJSONString(context), AgentChatContext.class));
            }
            chat.setContext(new AgentChatContext("customer", null, null, null, null, "SELF", "字".repeat(1000), null));
            assertTrue(validator.validate(chat).isEmpty());
            for (AgentChatContext invalid : List.of(
                    new AgentChatContext("customer", null, null, null, null, "../private", null, null),
                    new AgentChatContext("customer", null, null, null, null, "v".repeat(129), null, null),
                    new AgentChatContext("customer", null, null, null, null, null, "字".repeat(1001), null),
                    new AgentChatContext("unknown", CUSTOMER, null, null, null, null, null, null),
                    new AgentChatContext(null, null, Collections.nCopies(51, CUSTOMER), null, null, null, null, null),
                    new AgentChatContext(null, null, null, null, Collections.nCopies(11, CUSTOMER), null, null, null),
                    new AgentChatContext(null, null, null, "条".repeat(1001), null, null, null, null),
                    new AgentChatContext(null, null, null, null,
                            List.of(new AgentChatContext.Reference("customer", "../private", "客户")), null, null, null),
                    new AgentChatContext(null, new AgentChatContext.Reference("admin", "1", "客户"),
                            null, null, null, null, null, null))) {
                chat.setContext(invalid);
                assertFalse(validator.validate(chat).isEmpty());
            }
        }

        var request = AgentRunCreateRequest.builder().message("查看").build();
        var plain = AgentRunResult.eventData(JSON.toJSONString(request));
        assertFalse(plain.containsKey("context"));
        var withContext = request.toBuilder().context(CONTEXT).build();
        var payload = AgentRunResult.eventData(JSON.toJSONString(withContext));
        assertEquals("查看", payload.get("message"));
        assertEquals(AgentRunResult.eventData(JSON.toJSONString(CONTEXT)), payload.get("context"));
        assertFalse(withContext.toString().contains(CUSTOMER.name()));
    }
}
