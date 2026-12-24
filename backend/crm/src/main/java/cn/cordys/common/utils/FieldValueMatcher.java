package cn.cordys.common.utils;

import cn.cordys.common.dto.condition.FilterCondition.CombineConditionOperator;

import java.util.List;
import java.util.Objects;

/**
 * 审批分支和通知触发条件共用的单个字段值匹配规则。
 */
public final class FieldValueMatcher {

    public static final int RANGE_SIZE = 2;

    private FieldValueMatcher() {
    }

    /**
     * 调用方先解析动态条件和业务专用操作符。仅 null 视为空，其他操作符遇到实际值为空或匹配异常时均不命中。
     */
    public static boolean matches(Object actualValue, Object expectedValue, CombineConditionOperator operator) {
        if (operator == CombineConditionOperator.EMPTY) {
            return actualValue == null;
        }
        if (operator == CombineConditionOperator.NOT_EMPTY) {
            return actualValue != null;
        }
        if (actualValue == null) {
            return false;
        }

        try {
            return switch (operator) {
            case EQUALS -> matchEquals(actualValue, expectedValue);
            case NOT_EQUALS -> !matchEquals(actualValue, expectedValue);
            case CONTAINS -> matchContains(actualValue, expectedValue);
            case NOT_CONTAINS -> !matchContains(actualValue, expectedValue);
            case IN -> matchIn(actualValue, expectedValue);
            case NOT_IN -> !matchIn(actualValue, expectedValue);
            case GT -> compare(actualValue, expectedValue) > 0;
            case LT -> compare(actualValue, expectedValue) < 0;
            case GE -> compare(actualValue, expectedValue) >= 0;
            case LE -> compare(actualValue, expectedValue) <= 0;
            case BETWEEN -> matchBetween(actualValue, expectedValue);
            default -> false;
            };
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 优先按数字比较，无法转为数字时按字符串排序。通知判断新旧值是否变化时也直接使用此比较，
     * 此时 null 参与字符串比较，不使用条件匹配的空值规则。
     */
    public static int compare(Object actualValue, Object expectedValue) {
        if (actualValue instanceof Number actualNum && expectedValue instanceof Number expectedNum) {
            return Double.compare(actualNum.doubleValue(), expectedNum.doubleValue());
        }
        try {
            double actual = Double.parseDouble(String.valueOf(actualValue));
            double expected = Double.parseDouble(String.valueOf(expectedValue));
            return Double.compare(actual, expected);
        } catch (NumberFormatException e) {
            return String.valueOf(actualValue).compareTo(String.valueOf(expectedValue));
        }
    }

    private static boolean matchEquals(Object actualValue, Object expectedValue) {
        if (actualValue instanceof List<?> actualList && expectedValue instanceof List<?> expectedList) {
            return actualList.equals(expectedList);
        }
        return Objects.equals(actualValue, expectedValue);
    }

    private static boolean matchContains(Object actualValue, Object expectedValue) {
        return String.valueOf(actualValue).contains(String.valueOf(expectedValue));
    }

    private static boolean matchIn(Object actualValue, Object expectedValue) {
        if (expectedValue instanceof List<?> expectedList) {
            if (actualValue instanceof List<?> actualList) {
                // 多值字段只需有一个选项命中。
                return actualList.stream().anyMatch(expectedList::contains);
            }
            return expectedList.contains(actualValue);
        }
        return false;
    }

    private static boolean matchBetween(Object actualValue, Object expectedValue) {
        if (expectedValue instanceof List<?> rangeList && rangeList.size() == RANGE_SIZE) {
            Object min = rangeList.getFirst();
            Object max = rangeList.getLast();
            return compare(actualValue, min) >= 0 && compare(actualValue, max) <= 0;
        }
        return false;
    }
}
