package cn.cordys.crm.agent.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

/**
 * Agent MCP 写入类工具的统一操作结果
 */
@Data
@Builder
@Schema(description = "Agent 工具操作结果（success=true 表示已落库生效，模型可直接按成功总结）")
public class AgentToolResult {

    @Schema(description = "是否成功；true=调用成功且记录已落库生效，false=失败（原因见 message）")
    private boolean success;

    @Schema(description = "本次新增的术语发现记录数")
    private Integer count;

    @Schema(description = "结果说明（模型可直接引用的一句话总结）")
    private String message;

    /**
     * 批量写入成功：携带创建数量。
     */
    public static AgentToolResult success(int count, String message) {
        return AgentToolResult.builder()
                .success(true)
                .count(count)
                .message(message)
                .build();
    }
}
