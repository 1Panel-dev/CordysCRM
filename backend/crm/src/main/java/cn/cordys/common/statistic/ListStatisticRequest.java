package cn.cordys.common.statistic;

import cn.cordys.common.dto.condition.BaseCondition;
import com.fasterxml.jackson.annotation.JsonCreator;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;
import java.util.Set;

/**
 * 主列表统计沿用列表筛选条件，不接收分页、排序或数据库列名。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ListStatisticRequest extends BaseCondition {

    @Schema(description = "汇总字段，最多三个，不传时只返回原有金额统计")
    @Size(max = 3)
    private List<@NotNull @Valid AggregateField> aggregateFields;

    public record AggregateField(@Schema(description = "表单字段 ID 或内置业务键") @NotBlank String fieldId,
            @NotEmpty Set<@NotNull Method> methods) {
    }

    public enum Method {
        SUM, AVG, MAX, MIN;

        // 只接收方法名，避免把 JSON 数字按枚举序号解释。
        @JsonCreator
        public static Method from(String value) {
            return Method.valueOf(value);
        }
    }
}
