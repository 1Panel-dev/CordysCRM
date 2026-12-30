package cn.cordys.crm.agent.dto;

import cn.cordys.common.dto.BasePageRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
@Schema(description = "对话历史查询")
public class AgentConversationQueryRequest extends BasePageRequest {

    @Schema(description = "搜索关键字（对话标题）")
    private String keyword;
}
