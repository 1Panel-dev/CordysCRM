package cn.cordys.crm.agent.dto;

import cn.cordys.common.dto.BasePageRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
public class AgentTermDiscoveryQueryRequest extends BasePageRequest {

    @Schema(description = "搜索关键字（未定义术语）")
    private String keyword;
}
