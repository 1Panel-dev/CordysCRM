package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class AgentTermDiscoveryAdoptRequest {

    @NotBlank
    @Schema(description = "术语发现记录ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private String id;

    @NotBlank
    @Schema(description = "分类ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private String catalogId;

    @Schema(description = "采纳后的标准术语，未指定时使用原发现词")
    private String standardTerm;

    @Schema(description = "同义词")
    private String alsoCalled;

    @Schema(description = "禁用词")
    private String avoidThese;

    @Schema(description = "使用场景")
    private String useCase;

    @Schema(description = "系统映射")
    private String systemReference;

    @Schema(description = "启用状态")
    private Boolean enable;
}
