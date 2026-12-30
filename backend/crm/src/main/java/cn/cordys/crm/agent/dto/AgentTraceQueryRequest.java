package cn.cordys.crm.agent.dto;

import cn.cordys.common.dto.BasePageRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "AI执行日志查询参数")
public class AgentTraceQueryRequest extends BasePageRequest {

    @Schema(description = "操作人")
    private String operator;

    @Schema(description = "状态")
    private String status;

    @Schema(description = "开始时间")
    private Long startTime;

    @Schema(description = "结束时间")
    private Long endTime;
}
