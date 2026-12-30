package cn.cordys.crm.agent.domain;

import cn.cordys.common.domain.BaseModel;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Table;
import lombok.Data;

import java.io.Serial;

@Data
@Table(name = "agent_term")
public class AgentTerm extends BaseModel {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "分类ID")
    private String catalogId;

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

    @Schema(description = "组织ID")
    private String organizationId;
}
