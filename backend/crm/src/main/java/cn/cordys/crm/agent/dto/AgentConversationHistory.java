package cn.cordys.crm.agent.dto;

import cn.cordys.crm.agent.domain.AgentConversation;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AgentConversationHistory {

    @Schema(description = "对话信息")
    private AgentConversation conversation;

    @Schema(description = "消息记录")
    private List<AgentMessageHistoryItem> messages;
}
