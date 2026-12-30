package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
@Schema(description = "批量查询对话状态请求")
public class AgentChatStatusRequest {

    @NotEmpty
    @Size(max = 100)
    @Schema(description = "请求ID集合，最多100个", requiredMode = Schema.RequiredMode.REQUIRED)
    private List<@NotBlank String> requestIds;
}
