package cn.cordys.crm.agent.domain;

import cn.cordys.common.domain.BaseModel;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Table;
import lombok.Data;

import java.io.Serial;

@Data
@Table(name = "agent_conversation")
public class AgentConversation extends BaseModel {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "对话标题")
    private String title;

    @Schema(description = "用户ID")
    private String userId;

    @Schema(description = "组织ID")
    private String organizationId;
}
