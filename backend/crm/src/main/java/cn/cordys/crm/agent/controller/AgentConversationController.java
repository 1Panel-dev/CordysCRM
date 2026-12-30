package cn.cordys.crm.agent.controller;

import cn.cordys.common.pager.Pager;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.agent.chat.AgentConversationService;
import cn.cordys.crm.agent.domain.AgentConversation;
import cn.cordys.crm.agent.dto.AgentConversationHistory;
import cn.cordys.crm.agent.dto.AgentConversationQueryRequest;
import cn.cordys.crm.agent.dto.AgentConversationRenameRequest;
import cn.cordys.security.SessionUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "Agent 对话历史")
@RestController
@RequestMapping("/agent-conversation")
@RequiredArgsConstructor
public class AgentConversationController {

    private final AgentConversationService agentConversationService;

    @PostMapping("/page")
    @Operation(operationId = "agentPageConversations", summary = "分页获取历史对话列表")
    public Pager<List<AgentConversation>> page(@Validated @RequestBody AgentConversationQueryRequest request) {
        return agentConversationService.page(request,
                SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @GetMapping("/get/{conversationId}")
    @Operation(operationId = "agentGetConversation", summary = "获取对话消息详情")
    public AgentConversationHistory get(@PathVariable("conversationId") String conversationId) {
        return agentConversationService.getHistory(conversationId,
                SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @DeleteMapping("/delete/{conversationId}")
    @Operation(operationId = "agentDeleteConversation", summary = "删除对话及其全部消息")
    public void delete(@PathVariable("conversationId") String conversationId) {
        agentConversationService.delete(conversationId,
                SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PutMapping("/rename/{conversationId}")
    @Operation(operationId = "agentRenameConversation", summary = "重命名对话标题")
    public void rename(@PathVariable("conversationId") String conversationId,
            @Valid @RequestBody AgentConversationRenameRequest request) {
        agentConversationService.rename(conversationId, request.getTitle(),
                SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }
}
