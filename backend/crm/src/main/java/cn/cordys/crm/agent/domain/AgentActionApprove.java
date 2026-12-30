package cn.cordys.crm.agent.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Table;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

@Data
@Table(name = "agent_action_approve")
public class AgentActionApprove implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private String id;

    @Schema(description = "审核类型")
    private String type;

    @Schema(description = "审核主题")
    private String topic;

    @Schema(description = "审核概括")
    private String summary;

    @Schema(description = "审核上下文")
    private String content;

    @Schema(description = "审核用户")
    private String userId;

    @Schema(description = "状态：PENDING-待确认 / CONFIRMED-已确认 / ABANDONED-已遗弃")
    private String status;

    @Schema(description = "组织ID")
    private String organizationId;

    @Schema(description = "创建人")
    private String createUser;

    @Schema(description = "创建时间")
    private Long createTime;
}
