package cn.cordys.crm.agent.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

/**
 * 模型 Token 用量详情。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonIgnoreProperties(ignoreUnknown = true)
public class ModelTokenUsage implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long inputTokens;
    private Long outputTokens;
    private Long callCount;
    private Long successCount;
    private Long failureCount;
    private Long fallbackCount;
    private Long totalLatencyMs;
}
