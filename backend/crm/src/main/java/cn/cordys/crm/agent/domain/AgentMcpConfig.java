package cn.cordys.crm.agent.domain;

import cn.cordys.common.domain.BaseModel;
import com.fasterxml.jackson.annotation.JsonAlias;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.ToString;

import java.io.Serial;

/**
 * 用户级 MCP 配置
 */
@Data
@Table(name = "agent_mcp_config")
public class AgentMcpConfig extends BaseModel {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "MCP配置名称")
    private String name;

    @Schema(description = "MCP配置描述")
    private String description;

    @Schema(description = "MCP配置JSON文本")
    @JsonAlias("config_json")
    @ToString.Exclude
    private String configJson;

    @Schema(description = "用户ID")
    @JsonAlias("user_id")
    private String userId;

    @Schema(description = "组织ID")
    @JsonAlias("organization_id")
    private String organizationId;
}
