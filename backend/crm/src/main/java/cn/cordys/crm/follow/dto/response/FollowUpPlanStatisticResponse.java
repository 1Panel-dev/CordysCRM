package cn.cordys.crm.follow.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 个人中心待执行跟进计划全量统计，未填写预计时间的计划只计入总数。
 */
@Data
public class FollowUpPlanStatisticResponse {

    @Schema(description = "待执行计划总数")
    private long total;

    @Schema(description = "已填写预计时间的计划数")
    private long scanned;

    @Schema(description = "按上海时区今日到期的计划数")
    private long today;

    @Schema(description = "逾期严格超过 48 小时的计划数")
    private long overdue48h;
}
