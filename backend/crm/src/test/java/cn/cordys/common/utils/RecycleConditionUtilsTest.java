package cn.cordys.common.utils;

import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.customer.domain.CustomerPoolRecycleRule;
import cn.cordys.crm.customer.service.CustomerPoolService;
import cn.cordys.crm.lead.domain.Lead;
import cn.cordys.crm.lead.domain.LeadPoolRecycleRule;
import cn.cordys.crm.lead.service.LeadPoolService;
import cn.cordys.crm.opportunity.domain.Opportunity;
import cn.cordys.crm.opportunity.domain.OpportunityRule;
import cn.cordys.crm.opportunity.service.OpportunityRuleService;
import cn.cordys.crm.system.constants.RecycleConditionColumnKey;
import cn.cordys.crm.system.constants.RecycleConditionOperator;
import cn.cordys.crm.system.constants.RecycleConditionScopeKey;
import cn.cordys.crm.system.dto.RuleConditionDTO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecycleConditionUtilsTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "DYNAMICS|2,day|CUSTOM,2,BEFORE_DAY",
            "DYNAMICS|3,week|CUSTOM,3,BEFORE_WEEK",
            "DYNAMICS|4,month|CUSTOM,4,BEFORE_MONTH",
            "DYNAMICS|1,other|CUSTOM,1,other",
            "DYNAMICS|TODAY|TODAY",
            "DYNAMICS|CUSTOM,5,AFTER_MONTH|CUSTOM,5,AFTER_MONTH",
            "FIXED|100,200|100,200"
    })
    void 仅转换两段式动态时间且重复转换不影响结果(String operator, String value, String expected) {
        RuleConditionDTO condition = new RuleConditionDTO(RecycleConditionColumnKey.CREATE_TIME, operator, value, null);

        RecycleConditionUtils.normalizeLegacyDynamicTime(condition);
        assertEquals(expected, condition.getValue());
        RecycleConditionUtils.normalizeLegacyDynamicTime(condition);
        assertEquals(expected, condition.getValue());
    }

    @Test
    void 入库范围优先创建其次领取没有指定时任一匹配即可() {
        RuleConditionDTO condition = new RuleConditionDTO(RecycleConditionColumnKey.STORAGE_TIME,
                RecycleConditionOperator.FIXED.name(), "100,200", List.of());

        assertTrue(RecycleConditionUtils.matchPoolTime(condition, 99L, 100L, 201L));
        assertTrue(RecycleConditionUtils.matchPoolTime(condition, 200L, 201L, 99L));
        assertFalse(RecycleConditionUtils.matchPoolTime(condition, 99L, 201L, 150L));
        condition.setScope(List.of(RecycleConditionScopeKey.PICKED));
        assertFalse(RecycleConditionUtils.matchPoolTime(condition, 100L, 201L, 150L));
        assertTrue(RecycleConditionUtils.matchPoolTime(condition, 99L, null, 201L));
        condition.setScope(List.of(RecycleConditionScopeKey.PICKED, RecycleConditionScopeKey.CREATED));
        assertFalse(RecycleConditionUtils.matchPoolTime(condition, 99L, 100L, 150L));
    }

    @ParameterizedTest
    @CsvSource({ "AND,201,false", "AND,100,true", "OR,201,true" })
    void 公海与线索池都按规则组合入库时间和跟进时间(String operator, long followTime, boolean expected) {
        String conditions = """
                [
                  {"column":"storageTime","scope":["Picked"],"operator":"FIXED","value":"100,200"},
                  {"column":"followTime","operator":"FIXED","value":"100,200"}
                ]
                """;
        Customer customer = new Customer();
        customer.setCreateTime(99L);
        customer.setCollectionTime(150L);
        customer.setFollowTime(followTime);
        CustomerPoolRecycleRule customerRule = new CustomerPoolRecycleRule();
        customerRule.setOperator(operator);
        customerRule.setCondition(conditions);
        assertEquals(expected, new CustomerPoolService().checkRecycled(customer, customerRule));

        Lead lead = new Lead();
        lead.setCreateTime(99L);
        lead.setCollectionTime(150L);
        lead.setFollowTime(followTime);
        LeadPoolRecycleRule leadRule = new LeadPoolRecycleRule();
        leadRule.setOperator(operator);
        leadRule.setCondition(conditions);
        assertEquals(expected, new LeadPoolService().checkRecycled(lead, leadRule));
    }

    @ParameterizedTest
    @CsvSource({ "AND,false", "OR,true" })
    void 商机关闭仍按阶段和创建时间判断(String operator, boolean expected) {
        Opportunity opportunity = new Opportunity();
        opportunity.setCreateTime(201L);
        opportunity.setStage("won");
        OpportunityRule rule = new OpportunityRule();
        rule.setOperator(operator);
        rule.setCondition("""
                [
                  {"column":"opportunityStage","operator":"IN","value":"won"},
                  {"column":"createTime","operator":"FIXED","value":"100,200"}
                ]
                """);

        assertEquals(expected, new OpportunityRuleService().checkClosed(opportunity, rule));
    }

    @Test
    void 空条件与短路判断沿用原有组合语义() {
        assertTrue(RecycleConditionUtils.matchesRule("AND", "[]", condition -> false));
        assertFalse(RecycleConditionUtils.matchesRule("OR", "[]", condition -> true));
        String conditions = "[{\"value\":\"ok\"},{}]";

        assertTrue(RecycleConditionUtils.matchesRule("OR", conditions, condition -> condition.getValue().equals("ok")));
        assertFalse(RecycleConditionUtils.matchesRule("AND", conditions, condition -> condition.getValue().isEmpty()));
    }
}
