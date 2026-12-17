package cn.cordys.crm.follow.dto.request;

import cn.cordys.common.statistic.ListStatisticRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 跟进计划主列表按当前状态和筛选条件汇总。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class PlanHomeStatisticRequest extends ListStatisticRequest {

    @Schema(description = "计划状态，为空或 ALL 时不限制状态")
    private String status;
}
