package cn.cordys.common.utils;

import cn.cordys.common.dto.condition.FilterCondition.CombineConditionOperator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FieldValueMatcherTest {

    @ParameterizedTest
    @EnumSource(CombineConditionOperator.class)
    void onlyEmptyMatchesNullActualValue(CombineConditionOperator operator) {
        assertEquals(operator == CombineConditionOperator.EMPTY, FieldValueMatcher.matches(null, null, operator));
    }

    @ParameterizedTest
    @CsvSource({
            "EMPTY, '', , false",
            "NOT_EMPTY, '', , true",
            "EQUALS, 01, 1, false",
            "NOT_EQUALS, A, a, true",
            "CONTAINS, Abc, bc, true",
            "NOT_CONTAINS, Abc, a, true",
            "GT, 10, 2, true",
            "LT, 2, 10, true",
            "GE, 02, 2.0, true",
            "LE, 3, 3.0, true",
            "GT, B, A, true",
            "LT, A, B, true",
            "IN, x, x, false",
            "NOT_IN, x, x, true",
            "NOT_EQUAL_ORIGINAL, a, b, false"
    })
    void matchesScalarValues(CombineConditionOperator operator, String actual, String expected, boolean matches) {
        assertEquals(matches, FieldValueMatcher.matches(actual, expected, operator));
    }

    @ParameterizedTest
    @MethodSource("listConditions")
    void matchesListsAndInclusiveRanges(CombineConditionOperator operator, Object actual, List<?> expected,
            boolean matches) {
        assertEquals(matches, FieldValueMatcher.matches(actual, expected, operator));
    }

    private static Stream<Arguments> listConditions() {
        return Stream.of(
                Arguments.of(CombineConditionOperator.EQUALS, List.of(1, 2), List.of(1, 2), true),
                Arguments.of(CombineConditionOperator.EQUALS, List.of(2, 1), List.of(1, 2), false),
                Arguments.of(CombineConditionOperator.IN, "a", List.of("a", "b"), true),
                Arguments.of(CombineConditionOperator.IN, List.of(1, 2), List.of(2, 3), true),
                Arguments.of(CombineConditionOperator.NOT_IN, List.of(1, 2), List.of(2, 3), false),
                Arguments.of(CombineConditionOperator.NOT_IN, List.of(1, 2), List.of(3), true),
                Arguments.of(CombineConditionOperator.BETWEEN, 2, List.of(2, 10), true),
                Arguments.of(CombineConditionOperator.BETWEEN, "10", List.of(2, 10), true),
                Arguments.of(CombineConditionOperator.BETWEEN, 11, List.of(2, 10), false),
                Arguments.of(CombineConditionOperator.BETWEEN, 5, List.of(10, 2), false),
                Arguments.of(CombineConditionOperator.BETWEEN, 5, List.of(5), false),
                Arguments.of(CombineConditionOperator.BETWEEN, 5, List.of(1, 5, 10), false));
    }

    @ParameterizedTest
    @CsvSource({ "2, 2.0, 0", "10, 2, 1", "B, C, -1", ", , 0", ", null, 0", ", 1, 1" })
    void comparesOldAndNewValuesWithoutApplyingEmptyOperator(String oldValue, String newValue, int sign) {
        assertEquals(sign, Integer.signum(FieldValueMatcher.compare(oldValue, newValue)));
    }

    @Test
    void onlyConditionMatchingTreatsComparisonErrorsAsNonMatches() {
        Object invalid = new Object() {
            @Override
            public String toString() {
                throw new IllegalStateException();
            }
        };

        assertFalse(FieldValueMatcher.matches(invalid, 1, CombineConditionOperator.GT));
        assertThrows(IllegalStateException.class, () -> FieldValueMatcher.compare(invalid, 1));
    }
}
