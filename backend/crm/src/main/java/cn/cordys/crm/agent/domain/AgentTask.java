package cn.cordys.crm.agent.domain;

import cn.cordys.common.domain.BaseModel;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Table;
import lombok.Data;

import java.io.Serial;

@Data
@Table(name = "agent_task")
public class AgentTask extends BaseModel {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "任务名称")
    private String name;

    @Schema(description = "触发类型")
    private String triggerType;

    @Schema(description = "执行条件")
    private String executionCondition;

    @Schema(description = "执行动作")
    private String executionAction;

    @Schema(description = "确认级别")
    private String confirmationLevel;

    @Schema(description = "适用模型")
    private String applicableModel;

    @Schema(description = "启用状态")
    private boolean enable;

    @Schema(description = "组织ID")
    private String organizationId;
}
