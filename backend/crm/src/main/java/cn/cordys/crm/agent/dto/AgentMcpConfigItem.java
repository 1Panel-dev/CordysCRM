package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
public class AgentMcpConfigItem {

    @Schema(description = "配置ID")
    private String id;

    @Schema(description = "配置名称")
    private String name;
}
