package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
@Schema(description = "Agent 行动审核列表项")
public class AgentActionApproveResponse {

    @Schema(description = "ID")
    private String id;

    @Schema(description = "审核类型")
    private String type;

    @Schema(description = "审核主题")
    private String topic;

    @Schema(description = "审核概括")
    private String summary;
}
