package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/**
 * 指定目标状态，重复提交同一请求不会反向切换。
 */
public record AgentStatusRequest(@NotNull @Schema(description = "是否启用") Boolean enable) {
}
