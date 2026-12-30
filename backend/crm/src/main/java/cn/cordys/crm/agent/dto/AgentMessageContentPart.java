package cn.cordys.crm.agent.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

/**
 * 历史消息中用户消息的结构化内容片段。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "对话消息内容片段")
public class AgentMessageContentPart {

    @Schema(description = "片段类型：text/image/file/context")
    private String type;

    @Schema(description = "文本内容 (类型为text时存在)")
    private String text;

    @ToString.Exclude
    @Schema(description = "本轮页面和引用标签（仅 context 片段）")
    private AgentChatContext context;

    @Schema(description = "附件ID")
    private String fileId;

    @Schema(description = "附件名称")
    private String name;

    @Schema(description = "附件内容类型")
    private String contentType;

    @Schema(description = "附件大小")
    private Long size;
}
