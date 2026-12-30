package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

/**
 * 模型详情单独定义响应字段，禁止将保存密钥的持久化对象直接返回给客户端。
 */
public record AgentModelDetailResponse(
        String id, String displayName, String modelName, String provider, String apiUrl,
        @Schema(description = "已脱敏的 API Key") String apiKey, boolean enable,
        BigDecimal userDailyLimit, BigDecimal globalDailyLimit, String modelParams,
        String organizationId, String scope, String userId, String createUser, String updateUser,
        Long createTime, Long updateTime) {
}
