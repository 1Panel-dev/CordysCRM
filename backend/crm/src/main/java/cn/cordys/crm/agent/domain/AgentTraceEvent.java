package cn.cordys.crm.agent.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Table;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * id 与 agent_trace.id 一一对应；prompt/trace 为二进制字段，可保存 UTF-8 原文或 CRM ZIP。
 */
@Data
@Table(name = "agent_trace_event")
public class AgentTraceEvent implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "ID，与agent_trace表id一致", requiredMode = Schema.RequiredMode.REQUIRED)
    private String id;

    @Schema(description = "原始输入（UTF-8 或 ZIP）")
    private byte[] prompt;

    @Schema(description = "响应内容（UTF-8 或 ZIP）")
    private byte[] trace;
}
