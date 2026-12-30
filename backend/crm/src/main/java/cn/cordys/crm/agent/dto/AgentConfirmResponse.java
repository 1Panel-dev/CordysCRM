package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
@Schema(description = "确认回答的响应")
public class AgentConfirmResponse {

    @Schema(description = "是否成功")
    private boolean success;

    @Schema(description = "仅当交互已明确失效时为 true，其他失败允许重试")
    private boolean expired;

    @Schema(description = "交互ID")
    private String dialogId;

    @Schema(description = "操作的失败原因")
    private String errorMessage;

    public static AgentConfirmResponse expired(String interactionId) {
        return builder().dialogId(interactionId).expired(true).errorMessage("交互已失效").build();
    }
}
