package cn.cordys.crm.search.service;

import cn.cordys.common.dto.condition.FilterCondition;
import cn.cordys.crm.search.domain.UserSearchConfig;
import cn.cordys.crm.search.service.global.GlobalLeadSearchService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class GlobalSearchConditionTest {

    private final BaseSearchService<?, ?> service = new GlobalLeadSearchService();

    @ParameterizedTest
    @ValueSource(strings = { "13800001111", " 138 0000 1111 ", "(+86)13800001111" })
    void defaultPhoneMatchesOriginalAndPrefixedValuesWithoutTrimming(String keyword) {
        FilterCondition condition = service.defaultPhoneCondition(keyword);

        assertEquals("phone", condition.getName());
        assertEquals("IN", condition.getOperator());
        assertEquals("DATA_SOURCE", condition.getType());
        assertFalse(condition.getMultipleValue());
        assertEquals(List.of(keyword, "(+86)" + keyword, "(+886)" + keyword, "(+852)" + keyword, "(+853)" + keyword),
                condition.getValue());
    }

    @Test
    void defaultNameUsesContainsWithOriginalKeyword() {
        FilterCondition condition = service.defaultNameCondition(" 客户 甲 ");

        assertEquals("name", condition.getName());
        assertEquals("CONTAINS", condition.getOperator());
        assertEquals("INPUT", condition.getType());
        assertEquals(" 客户 甲 ", condition.getValue());
    }

    @Test
    void configuredPhoneFieldStillUsesExactMatchWithoutWhitespace() {
        UserSearchConfig config = new UserSearchConfig();
        config.setType("PHONE");
        config.setBusinessKey("phone");
        List<FilterCondition> conditions = new ArrayList<>();

        service.buildOtherFilterCondition("org", config, " 138 0000 1111 ", conditions);

        assertEquals(1, conditions.size());
        assertEquals("EQUALS", conditions.getFirst().getOperator());
        assertEquals("PHONE", conditions.getFirst().getType());
        assertEquals("13800001111", conditions.getFirst().getValue());
    }
}
