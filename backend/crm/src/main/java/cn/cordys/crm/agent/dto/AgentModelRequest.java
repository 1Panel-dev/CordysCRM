package cn.cordys.crm.agent.dto;

import cn.cordys.common.groups.Updated;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.ToString;

import java.math.BigDecimal;

@Data
public class AgentModelRequest {

    @Schema(description = "ID（更新时必填）")
    @NotBlank(groups = Updated.class)
    private String id;

    @NotBlank
    @Schema(description = "模型展示名称", requiredMode = Schema.RequiredMode.REQUIRED)
    private String displayName;

    @Schema(description = "模型名称")
    private String modelName;

    @NotBlank
    @Schema(description = "模型供应商", requiredMode = Schema.RequiredMode.REQUIRED)
    private String provider;

    @Schema(description = "API请求地址")
    @Size(max = 255, message = "API请求地址长度不能超过255")
    private String apiUrl;

    @NotBlank
    @Schema(description = "API Key", requiredMode = Schema.RequiredMode.REQUIRED)
    @ToString.Exclude
    private String apiKey;

    @Schema(description = "启用状态")
    private Boolean enable;

    @Schema(description = "用户每日调用限制")
    private BigDecimal userDailyLimit;

    @Schema(description = "全局每日调用限制")
    private BigDecimal globalDailyLimit;

    @Schema(description = "模型参数")
    private String modelParams;
}
