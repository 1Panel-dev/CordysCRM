package cn.cordys.crm.agent.dto;

import cn.cordys.common.dto.BasePageRequest;
import cn.cordys.crm.agent.constants.AgentFeedbackReason;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.ZoneId;

@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "按补充说明、时间范围和原因查询用户反馈")
public class AgentFeedbackQueryRequest extends BasePageRequest {

    @Schema(description = "反馈开始时间（毫秒，含）")
    private Long startTime;

    @Schema(description = "反馈结束时间（毫秒，含）")
    private Long endTime;

    @Schema(description = "不满意原因，统计时忽略")
    private AgentFeedbackReason reason;

    @Schema(description = "导出时间使用的浏览器时区", example = "Asia/Shanghai")
    private ZoneId timeZone;

    public AgentFeedbackQueryRequest() {
        // 统计与导出复用筛选条件，无须指定分页参数。
        setCurrent(1);
        setPageSize(20);
    }
}
