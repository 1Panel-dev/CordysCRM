package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
public class AgentModelStrategyRequest {

    @Schema(description = "对话或通用系统模型 ID，按优先级排列，空字符串保留该位置")
    @Size(max = 1001)
    private List<@NotNull @Size(max = 32) String> chatModels;

    @Schema(description = "任务系统模型 ID，按优先级排列，空字符串保留该位置")
    @Size(max = 1001)
    private List<@NotNull @Size(max = 32) String> taskModels;

    @NotNull
    @Schema(description = "兼容原有自动降级设置", requiredMode = Schema.RequiredMode.REQUIRED)
    private Boolean fallback;
}
