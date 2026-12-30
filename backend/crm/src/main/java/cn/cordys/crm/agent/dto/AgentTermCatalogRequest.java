package cn.cordys.crm.agent.dto;

import cn.cordys.common.groups.Updated;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class AgentTermCatalogRequest {

    @Schema(description = "ID")
    @NotBlank(groups = Updated.class)
    private String id;

    @NotBlank
    @Schema(description = "分类名称", requiredMode = Schema.RequiredMode.REQUIRED)
    private String name;
}
