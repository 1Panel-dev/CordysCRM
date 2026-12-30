package cn.cordys.crm.agent.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Table;
import lombok.Data;

/**
 * runId 代表一次全局任务执行或一次对话，同 run 下可有 N 条 trace（每次 LLM 调用 = 一条）。
 * 其他表（agent_model_usage / agent_message / agent_task_execute_log）通过 runId 与本表归并。
 * prompt/trace 内容存放在 agent_trace_event 表。
 */
@Data
@Table(name = "agent_trace")
public class AgentTrace {

    @Schema(description = "ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private String id;

    @Schema(description = "名称")
    private String name;

    @Schema(description = "状态")
    private String status;

    @Schema(description = "操作人")
    private String operator;

    @Schema(description = "执行时间")
    private Long callTime;

    @Schema(description = "执行IP")
    private String callIp;

    @Schema(description = "执行ID(一次执行或对话，同 run 下可有 N 条)")
    private String runId;

    @Schema(description = "组织ID")
    private String organizationId;
}
