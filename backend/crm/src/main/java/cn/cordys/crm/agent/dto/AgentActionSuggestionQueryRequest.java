package cn.cordys.crm.agent.dto;

import cn.cordys.common.dto.BasePageRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
public class AgentActionSuggestionQueryRequest extends BasePageRequest {

    @Schema(description = "搜索关键字")
    private String keyword;

    @Schema(description = "用户ID")
    private String userId;
}
