package cn.cordys.crm.agent.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Table;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * Agent模型策略配置
 */
@Data
@Table(name = "agent_model_strategy")
public class AgentModelStrategy implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "id")
    private String id;

    @Schema(description = "对话或通用模型")
    private String chatModels;

    @Schema(description = "任务模型")
    private String taskModels;

    @Schema(description = "是否自动降级")
    private Boolean fallback;
}
