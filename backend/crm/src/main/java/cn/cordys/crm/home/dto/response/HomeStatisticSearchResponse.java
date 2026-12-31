package cn.cordys.crm.home.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 首页各周期统计值。数量使用整数，金额保留数据库汇总精度。
 */
@Data
public class HomeStatisticSearchResponse<T extends Number> {

    @Schema(description = "数值")
    private T value;

    @Schema(description = "较上期对比率")
    private Double priorPeriodCompareRate;
}
