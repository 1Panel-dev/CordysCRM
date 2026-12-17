package cn.cordys.common.statistic;

import cn.cordys.common.constants.FormKey;
import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.statistic.ListStatisticRequest.AggregateField;
import cn.cordys.common.statistic.ListStatisticRequest.Method;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.system.dto.field.FormulaField;
import cn.cordys.crm.system.dto.field.InputNumberField;
import cn.cordys.crm.system.dto.field.StatisticField;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ListStatisticTest {

    @Test
    void keepsRequestedKeysAndMethodsIncludingZeroAndNull() {
        var amount = readable(new FormulaField(), "amount-id");
        amount.setInternalKey("contractTotalAmount");
        var formula = readable(new FormulaField(), "formula");
        formula.setFormulaResultFormat("number");
        var service = service(amount, formula, readable(new StatisticField(), "stat"));
        var request = JSON.parseObject("""
                {"aggregateFields":[{"fieldId":"amount","methods":["SUM","AVG"]},
                  {"fieldId":"formula","methods":["MIN"]},{"fieldId":"stat","methods":["MAX"]}]}
                """, ListStatisticRequest.class);
        ListStatisticMapper mapper = (query, org, user, permission, columns) -> {
            assertEquals("amount", columns.getFirst().column());
            return Map.of("amount", BigDecimal.TEN, "averageAmount", BigDecimal.ONE,
                    "v0_SUM", BigDecimal.TEN, "v0_AVG", BigDecimal.ONE, "v1_MIN", BigDecimal.ZERO);
        };

        var result = service.aggregate(FormKey.CONTRACT, request, "user", "org", new DeptDataPermissionDTO(),
                mapper, new ListStatisticResponse());

        assertEquals(10.0, result.getAmount());
        assertEquals(1.0, result.getAverageAmount());
        assertEquals(Map.of("SUM", BigDecimal.TEN, "AVG", BigDecimal.ONE), result.getAggregateValues().get("amount"));
        assertEquals(Map.of("MIN", BigDecimal.ZERO), result.getAggregateValues().get("formula"));
        assertTrue(JSON.toJSONString(result).contains("\"stat\":{\"MAX\":null}"));
        assertFalse(JSON.toJSONString(new ListStatisticResponse()).contains("aggregateValues"));
    }

    @Test
    void aggregatesQuotationAmountByBusinessKey() {
        var amount = readable(new FormulaField(), "quotation-amount-id");
        amount.setInternalKey("quotationTotalAmount");
        var request = new ListStatisticRequest();
        request.setAggregateFields(List.of(new AggregateField("amount", Set.of(Method.SUM))));
        var result = service(amount).query(FormKey.QUOTATION, request, "user", "org",
                new DeptDataPermissionDTO(), (query, org, user, permission, columns) -> {
                    assertEquals("amount", columns.getFirst().column());
                    return Map.of("v0_SUM", BigDecimal.TEN);
                });
        assertEquals(BigDecimal.TEN, result.aggregateValues().get("amount").get("SUM"));
    }

    @Test
    void emptyResultRetainsActualFormIdAndOldDefaults() {
        var amount = readable(new FormulaField(), "actual-id");
        amount.setInternalKey("contractTotalAmount");
        var request = new ListStatisticRequest();
        request.setAggregateFields(List.of(new AggregateField("actual-id", Set.of(Method.SUM))));
        var result = service(amount).aggregate(FormKey.CONTRACT, request, "user", "org",
                new DeptDataPermissionDTO(), (query, org, user, permission, columns) -> null,
                new ListStatisticResponse());
        assertEquals(0.0, result.getAmount());
        assertEquals(0.0, result.getAverageAmount());
        assertTrue(JSON.toJSONString(result).contains("\"actual-id\":{\"SUM\":null}"));
    }

    @Test
    void rejectsUnsupportedFieldsBeforeQuerying() {
        var text = readable(new FormulaField(), "text");
        text.setFormulaResultFormat("text");
        var hidden = readable(new InputNumberField(), "hidden");
        hidden.setReadable(false);
        var ref = readable(new InputNumberField(), "ref");
        ref.setResourceFieldId("source");
        var service = service(text, hidden, ref);
        for (String id : List.of("text", "hidden", "ref", "unknown")) {
            var request = new ListStatisticRequest();
            request.setAggregateFields(List.of(new AggregateField(id, Set.of(Method.SUM))));
            assertThrows(GenericException.class, () -> service.aggregate(FormKey.CONTRACT, request, "user", "org",
                    new DeptDataPermissionDTO(), mock(ListStatisticMapper.class), new ListStatisticResponse()));
        }
    }

    @Test
    void rejectsUnsupportedMethodNamesAndOrdinals() {
        for (String method : List.of("\"COUNT\"", "0")) {
            String body = """
                    {"aggregateFields":[{"fieldId":"amount","methods":[%s]}]}
                    """.formatted(method);
            assertThrows(RuntimeException.class, () -> JSON.parseObject(body, ListStatisticRequest.class));
        }
    }

    @Test
    void validatesOptionalConfiguration() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            var request = new ListStatisticRequest();
            assertTrue(validator.validate(request).isEmpty());
            var field = new AggregateField("amount", Set.of(Method.SUM));
            request.setAggregateFields(List.of(field, field, field, field));
            assertFalse(validator.validate(request).isEmpty());
            request.setAggregateFields(List.of(new AggregateField("amount", Set.of())));
            assertFalse(validator.validate(request).isEmpty());
            request.setAggregateFields(List.of(new AggregateField("", Set.of(Method.MIN))));
            assertFalse(validator.validate(request).isEmpty());
        }
    }

    private static ListStatisticService service(BaseField... fields) {
        var config = new ModuleFormConfigDTO();
        config.setFields(List.of(fields));
        var cache = mock(ModuleFormCacheService.class);
        when(cache.getConfig("contract", "org")).thenReturn(config);
        when(cache.getConfig(FormKey.QUOTATION.getKey(), "org")).thenReturn(config);
        return new ListStatisticService(cache);
    }

    private static <T extends BaseField> T readable(T field, String id) {
        field.setId(id);
        field.setReadable(true);
        return field;
    }
}
