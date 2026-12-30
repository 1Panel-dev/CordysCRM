package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
public class AgentTaskExecuteLogResponse {

    @Schema(description = "ID")
    private String id;

    @Schema(description = "任务ID")
    private String taskId;

    @Schema(description = "执行时间")
    private Long executeTime;

    @Schema(description = "任务名称")
    private String taskName;

    @Schema(description = "触发原因")
    private String executeReason;

    @Schema(description = "执行状态:RUNNING / COMPLETED / STOPPED")
    private String status;

    @Schema(description = "执行结果")
    private String result;
}
