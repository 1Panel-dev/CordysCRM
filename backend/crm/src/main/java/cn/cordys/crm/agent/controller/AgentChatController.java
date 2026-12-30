package cn.cordys.crm.agent.controller;

import cn.cordys.common.utils.IpUtils;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.agent.chat.AgentChatAttachmentService;
import cn.cordys.crm.agent.chat.AgentChatService;
import cn.cordys.crm.agent.dto.AgentChatCancelRequest;
import cn.cordys.crm.agent.dto.AgentChatReconnectRequest;
import cn.cordys.crm.agent.dto.AgentChatRequest;
import cn.cordys.crm.agent.dto.AgentChatResponse;
import cn.cordys.crm.agent.dto.AgentChatStatusRequest;
import cn.cordys.crm.agent.dto.AgentConfirmRequest;
import cn.cordys.crm.agent.dto.AgentConfirmResponse;
import cn.cordys.crm.agent.dto.AgentFeedbackRequest;
import cn.cordys.crm.agent.dto.AgentModelOption;
import cn.cordys.crm.agent.service.AgentModelService;
import cn.cordys.security.SessionUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Map;

@Tag(name = "Agent 对话")
@RestController
@RequestMapping("/agent")
@RequiredArgsConstructor
public class AgentChatController {

    private final AgentChatService agentChatService;
    private final AgentChatAttachmentService agentChatAttachmentService;
    private final AgentModelService agentModelService;

    @GetMapping("/chat/models")
    @Operation(operationId = "agentListChatModels", summary = "查询对话可用模型")
    public List<AgentModelOption> listChatModels() {
        return agentModelService.getChatOptions(
                SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/chat")
    @Operation(operationId = "agentChat", summary = "简单对话")
    public AgentChatResponse chat(@Valid @RequestBody AgentChatRequest request) {
        return agentChatService.chat(request, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(operationId = "agentStreamChat", summary = "流式对话")
    public Flux<ServerSentEvent<String>> chatStream(
            @Valid @RequestBody AgentChatRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse response) {
        response.setHeader("X-Accel-Buffering", "no");
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-cache");
        return agentChatService.chatStream(request, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId(), IpUtils.getClientIpAddress(httpRequest));
    }

    @PostMapping(value = "/chat/reconnect", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(operationId = "agentReconnectChat", summary = "恢复流式对话")
    public Flux<ServerSentEvent<String>> reconnect(
            @Valid @RequestBody AgentChatReconnectRequest request,
            HttpServletResponse response) {
        response.setHeader("X-Accel-Buffering", "no");
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-cache");
        return agentChatService.reconnect(request.getConversationId(), request.getRequestId(),
                request.getLastSequence(), SessionUtils.getUserId(), OrganizationContext.getOrganizationId(),
                request.isAnswerPreview());
    }

    @PostMapping("/chat/status")
    @Operation(operationId = "agentGetRequestCompletion", summary = "批量查询对话完成状态")
    public Map<String, Boolean> getRequestCompletion(@Valid @RequestBody AgentChatStatusRequest request) {
        return agentChatService.getRequestCompletion(request.getRequestIds(), SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    @PostMapping(value = {"/chat/attachments", "/chat/file/upload"}, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(operationId = "agentUploadChatAttachments", summary = "上传对话文件")
    public List<String> uploadAttachments(@RequestPart("files") List<MultipartFile> files) {
        return agentChatAttachmentService.upload(files);
    }

    @PostMapping("/chat/cancel")
    @Operation(operationId = "agentCancelRun", summary = "取消对话")
    public void cancelRun(@Valid @RequestBody AgentChatCancelRequest request) {
        agentChatService.cancelRun(request.getConversationId(), request.getRunId(), request.getRequestId(),
                SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/chat/{runId}/like")
    @Operation(operationId = "agentLikeRun", summary = "点赞对话")
    public void like(@PathVariable("runId") String runId) {
        agentChatService.submitFeedback(runId, true, null, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }

    @PostMapping("/chat/{runId}/dislike")
    @Operation(operationId = "agentDislikeRun", summary = "点踩对话")
    public void dislike(
            @PathVariable("runId") String runId,
            @Valid @RequestBody(required = false) AgentFeedbackRequest feedback) {
        agentChatService.submitFeedback(runId, false, feedback == null ? null : feedback.getReason(),
                SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping("/chat/{runId}/feedback/cancel")
    @Operation(operationId = "agentCancelFeedback", summary = "取消对话反馈")
    public void cancelFeedback(@PathVariable("runId") String runId) {
        agentChatService.cancelFeedback(runId, SessionUtils.getUserId(), OrganizationContext.getOrganizationId());
    }

    @PostMapping({"/chat/interactions/{interactionId}/response", "/confirm/{interactionId}"})
    @Operation(operationId = "agentRespondToInteraction", summary = "回复交互问题或确认操作")
    public AgentConfirmResponse respondToInteraction(@PathVariable("interactionId") String interactionId,
            @Valid @RequestBody AgentConfirmRequest request) {
        return agentChatService.respondToInteraction(interactionId, request, SessionUtils.getUserId(),
                OrganizationContext.getOrganizationId());
    }
}
