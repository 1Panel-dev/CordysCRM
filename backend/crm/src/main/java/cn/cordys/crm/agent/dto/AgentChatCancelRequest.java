package cn.cordys.crm.agent.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
@Schema(description = "取消对话请求参数")
public class AgentChatCancelRequest {

    @Schema(description = "对话ID")
    private String conversationId;

    @Schema(description = "运行ID (Agent runId)")
    @JsonAlias("sessionId")
    @Pattern(regexp = "[0-9a-f]{32}|[0-9a-f-]{36}")
    private String runId;

    @Schema(description = "请求ID")
    private String requestId;

    @JsonIgnore
    @AssertTrue(message = "必须指定运行 ID 或请求 ID")
    public boolean isTargetPresent() {
        return (runId != null && !runId.isBlank()) || (requestId != null && !requestId.isBlank());
    }
}
