package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
public class AgentTermResponse {

    @Schema(description = "ID")
    private String id;

    @Schema(description = "分类ID")
    private String catalogId;

    @Schema(description = "分类名称")
    private String catalogName;

    @Schema(description = "标准术语")
    private String standardTerm;

    @Schema(description = "同义词")
    private String alsoCalled;

    @Schema(description = "禁用词")
    private String avoidThese;

    @Schema(description = "使用场景")
    private String useCase;

    @Schema(description = "系统映射")
    private String systemReference;

    @Schema(description = "启用状态")
    private boolean enable;

    @Schema(description = "创建人")
    private String createUser;

    @Schema(description = "更新人")
    private String updateUser;

    @Schema(description = "创建人名称")
    private String createUserName;

    @Schema(description = "更新人名称")
    private String updateUserName;

    @Schema(description = "创建时间")
    private Long createTime;

    @Schema(description = "更新时间")
    private Long updateTime;
}
