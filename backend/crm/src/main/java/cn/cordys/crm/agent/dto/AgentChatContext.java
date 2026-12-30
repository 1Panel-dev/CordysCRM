package cn.cordys.crm.agent.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 来自页面的本轮参考信息。对象 ID 仅供定位，读取和写入仍须按当前身份通过 CRM 工具校验。
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "页面和用户引用的业务对象")
public record AgentChatContext(
        @Pattern(regexp = RECORD_TYPE + "|dashboard") String page,
        @Valid Reference record,
        @Size(max = 50) List<@NotNull @Valid Reference> selected,
        @Size(max = 1000) String filters,
        @Size(max = 10) List<@NotNull @Valid Reference> references,
        @Pattern(regexp = RECORD_ID) String viewId,
        @Size(max = 1000) String keyword,
        @Valid ListFilter listFilter) {

    public static final String RECORD_TYPE = "customer|contact|opportunity|contract|lead|clue|followRecord|followPlan";
    public static final String RECORD_ID = "[A-Za-z0-9][A-Za-z0-9._:-]{0,127}";

    @JsonIgnore
    @AssertTrue(message = "仅业务列表支持视图、关键词及筛选条件，请刷新页面或移除页面上下文后重试")
    public boolean isListScopeValid() {
        return (viewId == null && keyword == null && listFilter == null)
                || (record == null && page != null && !"dashboard".equals(page));
    }

    // all 是普通表头筛选，and 和 any 分别保留高级筛选的 AND 或 OR 分组。
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ListFilter(
            @Size(max = 50) List<@NotNull @Valid Condition> all,
            @Size(max = 50) List<@NotNull @Valid Condition> and,
            @Size(max = 50) List<@NotNull @Valid Condition> any,
            Boolean incomplete) {

        public ListFilter {
            if (and != null && !and.isEmpty() && any != null && !any.isEmpty()) {
                throw new IllegalArgumentException("高级筛选不能同时包含 AND 和 OR 分组");
            }
        }

        // 通用 JSON 配置会忽略未知字段并将单项转为数组。筛选条件丢失会扩大查询范围，必须严格校验原始结构。
        @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
        static ListFilter from(Map<String, Object> input) {
            Object incomplete = input.get("incomplete");
            if (!Set.of("all", "and", "any", "incomplete").containsAll(input.keySet())
                    || (incomplete != null && !(incomplete instanceof Boolean))) {
                throw new IllegalArgumentException("列表筛选格式无效");
            }
            return new ListFilter(conditions(input.get("all")), conditions(input.get("and")),
                    conditions(input.get("any")), (Boolean) incomplete);
        }

        private static List<Condition> conditions(Object input) {
            // 缺省组在出站时省略，显式空数组必须保留。
            return Optional.ofNullable(input).map(group -> {
                if (!(group instanceof List<?> list) || list.size() > 50) {
                    throw new IllegalArgumentException("列表筛选每组最多 50 项");
                }
                return list.stream().map(ListFilter::condition).toList();
            }).orElse(null);
        }

        private static Condition condition(Object item) {
            if (!(item instanceof Map<?, ?> fields)
                    || !Set.of("name", "operator", "value").containsAll(fields.keySet())
                    || !(fields.get("name") instanceof String name)
                    || !(fields.get("operator") instanceof String operator)) {
                throw new IllegalArgumentException("列表筛选条件格式无效");
            }
            return new Condition(name, operator, fields.get("value"));
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Condition(
            @NotBlank @Size(max = 255) String name,
            @NotNull @Pattern(regexp = "[A-Z_]{1,32}") String operator,
            Object value) {

        public Condition(String name, String operator, Object value) {
            this.name = name;
            this.operator = operator;
            this.value = validatedValue(operator, value);
        }

        private static Object validatedValue(String operator, Object value) {
            if (value == null) {
                if ("EMPTY".equals(operator) || "NOT_EMPTY".equals(operator)) {
                    return null;
                }
                throw new IllegalArgumentException("列表筛选条件缺少值");
            }
            if (value instanceof List<?> items) {
                return validatedItems(items);
            }
            if (!isScalar(value)) {
                throw new IllegalArgumentException("列表筛选值无效");
            }
            return value;
        }

        private static List<?> validatedItems(List<?> items) {
            if (items.isEmpty() || items.size() > 100 || !items.stream().allMatch(Condition::isScalar)) {
                throw new IllegalArgumentException("列表筛选值仅允许 1 到 100 个标量");
            }
            return List.copyOf(items);
        }

        private static boolean isScalar(Object value) {
            // 与 cockpit 的 Number.MAX_SAFE_INTEGER 保持一致，超出范围的 ID 应按字符串传递。
            return value instanceof Boolean
                    || (value instanceof Number number && Math.abs(number.doubleValue()) <= 9_007_199_254_740_991L)
                    || (value instanceof String text && !text.isBlank() && text.length() <= 1000);
        }
    }

    public record Reference(
            @NotNull @Pattern(regexp = RECORD_TYPE) String type,
            @NotNull @Pattern(regexp = RECORD_ID) String id,
            @NotBlank @Size(max = 255) String name) {
    }
}
