package cn.cordys.crm.agent.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Table;
import lombok.Data;

@Data
@Table(name = "agent_term_discovery")
public class AgentTermDiscovery {

    @Schema(description = "ID")
    private String id;

    @Schema(description = "组织ID")
    private String organizationId;

    @Schema(description = "未定义术语")
    private String freeTerm;

    @Schema(description = "发现来源")
    private String source;

    @Schema(description = "建议映射")
    private String reference;

    @Schema(description = "创建时间")
    private Long createTime;
}
