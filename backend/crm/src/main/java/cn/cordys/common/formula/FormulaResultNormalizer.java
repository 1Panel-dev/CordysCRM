package cn.cordys.common.formula;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * 对齐前端 normalizeFormulaResult/keepDecimal 的结果归一化。
 */
public class FormulaResultNormalizer {

    private static final MathContext FORMULA_PRECISION = new MathContext(15, RoundingMode.HALF_UP);

    public Object normalize(Object result, int decimalPlaces, ExpectedType expectedType) {
        if (result == null) {
            return "";
        }
        if (expectedType == ExpectedType.STRING) {
            return javaScriptString(result);
        }
        if (result instanceof Number number) {
            return keepDecimal(number.doubleValue(), decimalPlaces);
        }
        if (result instanceof Boolean bool) {
            return bool ? "TRUE" : "FALSE";
        }
        return String.valueOf(result);
    }

    public String javaScriptString(Object value) {
        return switch (value) {
        case null -> "null";
        case Boolean bool -> Boolean.toString(bool);
        case Number number -> {
            double doubleValue = number.doubleValue();
            if (Double.isNaN(doubleValue)) {
                yield "NaN";
            }
            yield doubleValue == Math.rint(doubleValue)
                    ? Long.toString((long) doubleValue) : Double.toString(doubleValue);
        }
        default -> String.valueOf(value);
        };
    }

    private double keepDecimal(double value, int digits) {
        if (!Double.isFinite(value)) {
            return value;
        }
        BigDecimal normalized = BigDecimal.valueOf(value).round(FORMULA_PRECISION);
        return normalized.setScale(Math.max(digits, 0), RoundingMode.DOWN).doubleValue();
    }

    public enum ExpectedType {
        STRING,
        UNSPECIFIED
    }
}
