package cn.cordys.crm.agent.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Map;

/**
 * 可信运行端在显示确认前登记。每个 item 对应一次已通过预读的实际 MCP 工具调用。
 */
public record AgentActionRequest(
        @NotBlank @Size(max = 160) String requestId,
        @NotBlank @Size(max = 32) String conversationId,
        @NotBlank @Pattern(regexp = "[a-f0-9]{32}") String runId,
        @Positive long dispatchVersion,
        @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{1,64}") String proposalId,
        @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{1,64}") String interactionId,
        @NotBlank @Size(max = 48) String tool,
        @NotBlank @Size(max = 65536) String preview,
        @NotNull @Size(min = 1, max = 100) List<@NotNull @Valid Item> items) {

    @Override
    public String toString() {
        return "AgentActionRequest[runId=" + runId + "]";
    }

    public record Item(
            @NotBlank @Pattern(regexp = "crm_record_(create|update|batch_update|delete)") String tool,
            @NotBlank @Size(max = 262144) String argumentsJson,
            @NotNull @Size(max = 100) Map<@NotBlank @Size(max = 64) String, @NotNull @Positive Long> versions) {

        @Override
        public String toString() {
            return tool;
        }
    }

    public record Registered(String writeId, int previewVersion, long expiresAt) {
    }
}
