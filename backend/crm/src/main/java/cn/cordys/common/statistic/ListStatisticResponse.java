package cn.cordys.common.statistic;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.util.Map;

/**
 * 原金额统计保留默认零值，按需汇总的结果区分零和空值。
 */
@Data
public class ListStatisticResponse {

    @Schema(description = "总金额")
    private Double amount = 0.0;

    @Schema(description = "平均金额")
    private Double averageAmount = 0.0;

    @Schema(description = "按请求字段 ID 和统计方式返回的汇总值")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Map<String, Map<String, BigDecimal>> aggregateValues;
}
