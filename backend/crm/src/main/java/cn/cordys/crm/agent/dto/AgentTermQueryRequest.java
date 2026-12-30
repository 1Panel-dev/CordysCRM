package cn.cordys.crm.agent.dto;

import cn.cordys.common.dto.BasePageRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
public class AgentTermQueryRequest extends BasePageRequest {

    @Schema(description = "分类ID")
    private String catalogId;
}
