package cn.cordys.common.resolver.field;

import cn.cordys.crm.system.dto.field.FormulaField;
import cn.cordys.crm.system.dto.field.InputNumberField;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * @author jianxing
 */
public class FormulaResolver extends AbstractModuleFieldResolver<FormulaField> {

    @Override
    public void validate(FormulaField numberField, Object value) {
        validateRequired(numberField, value);

        if (value != null && !(value instanceof Number) && !(value instanceof String)) {
            throwValidateException(numberField.getName());
        }
    }

    @Override
    public Object convertToValue(FormulaField numberField, String value) {
        return transformToValue(numberField, value);
    }

    @Override
    public Object transformToValue(FormulaField numberField, String value) {
        if (value == null) {
            return null;
        }
        try {
            if (Strings.CI.equals(numberField.getFormulaResultFormat(), "number")) {
                if (isBlankOrNullStr(value)) {
                    return null;
                }
                BigDecimal actualDecimal = new BigDecimal(value).stripTrailingZeros();
                if (BooleanUtils.isTrue(numberField.getDecimalPlaces())) {
                    actualDecimal = actualDecimal.setScale(numberField.getPrecision(), RoundingMode.HALF_UP);
                }
                String formatActualVal;
                if (BooleanUtils.isTrue(numberField.getShowThousandsSeparator())) {
                    formatActualVal = InputNumberField.formatThousands(actualDecimal);
                } else {
                    formatActualVal = actualDecimal.toPlainString();
                }
                return formatActualVal;
            }
            return normalizeNumericText(value);
        } catch (Exception e) {
            return value;
        }
    }

    /**
     * 文本格式的公式结果如果本身是数值字符串(如 DECIMAL 转出的 0E-10), 统一转成普通数值格式
     */
    private String normalizeNumericText(String value) {
        try {
            return new BigDecimal(value.trim()).stripTrailingZeros().toPlainString();
        } catch (NumberFormatException e) {
            return value;
        }
    }

    @Override
    public Object textToValue(FormulaField field, String text) {
        try {
            if (BooleanUtils.isTrue(field.getShowThousandsSeparator())) {
                text = text.replace(",", StringUtils.EMPTY).replace("，", StringUtils.EMPTY);
            }
            return new BigDecimal(text);
        } catch (NumberFormatException e) {
            return text;
        }
    }
}
