package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class AgentModelResponse {

    @Schema(description = "模型ID")
    private String id;

    @Schema(description = "模型展示名称")
    private String displayName;

    @Schema(description = "模型名称")
    private String modelName;

    @Schema(description = "模型供应商")
    private String provider;

    @Schema(description = "API请求地址")
    private String apiUrl;

    @Schema(description = "启用状态")
    private boolean enable;

    @Schema(description = "用户每日调用限制")
    private BigDecimal userDailyLimit;

    @Schema(description = "全局每日调用限制")
    private BigDecimal globalDailyLimit;

    @Schema(description = "模型参数")
    private String modelParams;

    @Schema(description = "创建人")
    private String createUser;

    @Schema(description = "修改人")
    private String updateUser;

    @Schema(description = "创建人")
    private String createUserName;

    @Schema(description = "更新人")
    private String updateUserName;

    @Schema(description = "创建时间")
    private Long createTime;

    @Schema(description = "更新时间")
    private Long updateTime;

    @Schema(description = "今日使用总量")
    private BigDecimal dailyTotal;
}
