package cn.cordys.crm.agent.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Table;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

@Data
@Table(name = "agent_action_suggestion")
public class AgentActionSuggestion implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private String id;

    @Schema(description = "优先级")
    private Integer priority;

    @Schema(description = "行动主题")
    private String topic;

    @Schema(description = "行动概括")
    private String summary;

    @Schema(description = "行动上下文")
    private String content;

    @Schema(description = "建议用户")
    private String userId;

    @Schema(description = "状态：PENDING-待确认 / CONFIRMED-已确认 / ABANDONED-已遗弃")
    private String status;

    @Schema(description = "行动操作项")
    private String actions;

    @Schema(description = "组织ID")
    private String organizationId;

    @Schema(description = "创建人")
    private String createUser;

    @Schema(description = "创建时间")
    private Long createTime;
}
