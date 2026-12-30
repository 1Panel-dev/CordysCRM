package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 模型今日用量聚合结果,内部使用,不直接对外暴露。
 */
@Data
public class AgentModelDailyTotal {

    @Schema(description = "模型ID")
    private String modelId;

    @Schema(description = "今日使用总量")
    private BigDecimal dailyTotal;
}
