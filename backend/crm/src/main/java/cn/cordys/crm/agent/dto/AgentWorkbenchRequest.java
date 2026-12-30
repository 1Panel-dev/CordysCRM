package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
@Schema(description = "工作台重新生成参数")
public class AgentWorkbenchRequest {

    @Schema(description = "关注范围")
    private String focus;
}
