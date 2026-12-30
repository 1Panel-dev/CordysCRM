package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
@Schema(description = "对话模型选项")
public class AgentModelOption {

    @Schema(description = "模型ID")
    private String id;

    @Schema(description = "模型展示名称")
    private String name;

    @Schema(description = "配置层级：SYSTEM 系统，USER 个人")
    private String scope;

    @Schema(description = "是否为当前用户上次对话选中的模型")
    private boolean defaultModel;
}
