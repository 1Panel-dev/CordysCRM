package cn.cordys.crm.agent.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Table;
import lombok.Data;

@Data
@Table(name = "agent_task_execute_log")
public class AgentTaskExecuteLog {

    @Schema(description = "ID")
    private String id;

    @Schema(description = "任务ID")
    private String taskId;

    @Schema(description = "任务名称(执行时快照, 不受任务修改/删除影响)")
    private String taskName;

    @Schema(description = "组织ID(执行时快照)")
    private String organizationId;

    @Schema(description = "执行ID")
    private String runId;

    @Schema(description = "执行时间")
    private Long executeTime;

    @Schema(description = "触发原因")
    private String executeReason;

    @Schema(description = "执行状态:RUNNING / COMPLETED / STOPPED")
    private String status;

    @Schema(description = "执行结果")
    private String result;
}
