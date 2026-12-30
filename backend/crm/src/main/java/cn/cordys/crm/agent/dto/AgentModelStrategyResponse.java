package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

@Data
public class AgentModelStrategyResponse {

    @Schema(description = "当前组织的策略 ID")
    private String id;

    @Schema(description = "按优先级排列的对话或通用系统模型 ID，空字符串表示未配置")
    private List<String> chatModels;

    @Schema(description = "按优先级排列的任务系统模型 ID，空字符串表示未配置")
    private List<String> taskModels;

    @Schema(description = "兼容原有自动降级设置")
    private Boolean fallback;
}
