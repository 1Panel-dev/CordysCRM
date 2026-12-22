package cn.cordys.common.formula;

import cn.cordys.common.resolver.field.FormulaResolver;
import cn.cordys.crm.system.dto.field.FormulaField;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FormulaResolverTest {
    @Test
    void CRM原有展示与读取行为不受MCP截断规则影响() {
        FormulaField field = new FormulaField();
        field.setFormulaResultFormat("number");
        field.setDecimalPlaces(true);
        field.setPrecision(2);
        field.setShowThousandsSeparator(true);
        FormulaResolver resolver = new FormulaResolver();
        assertEquals("1,234.57", resolver.convertToValue(field, "1234.567"));
        assertEquals("1,234.57", resolver.transformToValue(field, "1234.567"));
        assertEquals("-1,234.57", resolver.transformToValue(field, "-1234.567"));
        field.setShowThousandsSeparator(false);
        field.setDecimalPlaces(false);
        assertEquals("-1234.567", resolver.transformToValue(field, "-1234.567"));
        assertEquals("TRUE", resolver.convertToValue(field, "TRUE"));
    }

    @Test
    void 文本格式公式结果中的数值字符串会规范化() {
        FormulaField field = new FormulaField();
        field.setFormulaResultFormat("text");
        FormulaResolver resolver = new FormulaResolver();
        assertEquals("0", resolver.transformToValue(field, "0E-10"));
        assertEquals("0", resolver.transformToValue(field, "0.0000000000"));
        assertEquals("1234", resolver.transformToValue(field, "1234.0000000000"));
        assertEquals("文本结果", resolver.transformToValue(field, "文本结果"));
    }
}
