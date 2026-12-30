package cn.cordys.crm.agent.domain;

import cn.cordys.common.domain.BaseModel;
import com.fasterxml.jackson.annotation.JsonAlias;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.ToString;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * Agent模型管理实体类
 */
@Data
@Table(name = "agent_model")
public class AgentModel extends BaseModel {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "模型展示名称")
    @JsonAlias("display_name")
    private String displayName;

    @Schema(description = "模型名称")
    @JsonAlias("model_name")
    private String modelName;

    @Schema(description = "模型供应商")
    private String provider;

    @Schema(description = "API请求地址")
    @JsonAlias("api_url")
    private String apiUrl;

    @Schema(description = "API Key")
    @JsonAlias("api_key")
    @ToString.Exclude
    private String apiKey;

    @Schema(description = "启用状态")
    private boolean enable;

    @Schema(description = "用户每日调用限制")
    @JsonAlias("user_daily_limit")
    private BigDecimal userDailyLimit;

    @Schema(description = "全局每日调用限制")
    @JsonAlias("global_daily_limit")
    private BigDecimal globalDailyLimit;

    @Schema(description = "模型参数")
    @JsonAlias("model_params")
    private String modelParams;

    @Schema(description = "组织ID")
    @JsonAlias("organization_id")
    private String organizationId;

    @Schema(description = "配置层级")
    private String scope;

    @Schema(description = "所属用户ID")
    @JsonAlias("user_id")
    private String userId;
}
