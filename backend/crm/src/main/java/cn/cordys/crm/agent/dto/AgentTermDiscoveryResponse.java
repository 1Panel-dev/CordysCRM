package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
public class AgentTermDiscoveryResponse {

    @Schema(description = "ID")
    private String id;

    @Schema(description = "未定义术语")
    private String freeTerm;

    @Schema(description = "发现来源")
    private String source;

    @Schema(description = "建议映射")
    private String reference;

    @Schema(description = "创建时间")
    private Long createTime;
}
