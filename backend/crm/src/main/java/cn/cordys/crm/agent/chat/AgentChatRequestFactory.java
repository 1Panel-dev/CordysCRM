package cn.cordys.crm.agent.chat;

import cn.cordys.common.constants.InternalUserView;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.agent.domain.AgentChatDispatch.Key;
import cn.cordys.crm.agent.domain.AgentModel;
import cn.cordys.crm.agent.dto.AgentChatContext;
import cn.cordys.crm.agent.dto.AgentChatRequest;
import cn.cordys.crm.agent.dto.AgentRunAttachment;
import cn.cordys.crm.agent.dto.AgentRunCreateRequest;
import cn.cordys.crm.agent.dto.AgentRunMcpServer;
import cn.cordys.crm.agent.mcp.AgentMcpConfigService;
import cn.cordys.crm.agent.service.AgentModelSelector;
import cn.cordys.crm.agent.service.AgentModelService;
import cn.cordys.crm.agent.utils.AgentMessageUtils;
import cn.cordys.crm.system.constants.UserViewResourceType;
import cn.cordys.crm.system.service.UserViewService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 把当前用户的页面、模型、附件和 MCP 配置转换为单次运行输入，不持久化运行凭据。
 */
@Slf4j
@Service
@RequiredArgsConstructor
class AgentChatRequestFactory {

    private static final Map<String, UserViewResourceType> LIST_VIEWS = Map.of(
            "customer", UserViewResourceType.CUSTOMER,
            "contact", UserViewResourceType.CUSTOMER_CONTACT,
            "lead", UserViewResourceType.CLUE,
            "clue", UserViewResourceType.CLUE,
            "opportunity", UserViewResourceType.OPPORTUNITY,
            "contract", UserViewResourceType.CONTRACT,
            "followRecord", UserViewResourceType.FOLLOW_RECORD,
            "followPlan", UserViewResourceType.FOLLOW_PLAN);

    private final AgentModelSelector agentModelSelector;
    private final AgentModelService agentModelService;
    private final AgentMcpConfigService agentMcpConfigService;
    private final AgentChatAttachmentService agentChatAttachmentService;
    private final UserViewService userViewService;

    // 失效的自定义视图可能被列表接口当作未筛选。只接受当前用户在本组织、当前模块启用的视图。
    static void validatePageView(AgentChatContext context, String currentUser, String orgId, UserViewService views) {
        if (context == null || context.viewId() == null) {
            return;
        }
        var resourceType = context.page() == null ? null : LIST_VIEWS.get(context.page());
        if (resourceType == null || context.record() != null) {
            throw new GenericException("当前页面不支持列表视图，请刷新页面或移除页面上下文后重试");
        }
        if (InternalUserView.isInternalUserView(context.viewId())) {
            return;
        }
        requireEnabledView(views, resourceType, context.viewId(), currentUser, orgId);
    }

    private static void requireEnabledView(UserViewService views, UserViewResourceType resourceType,
            String viewId, String currentUser, String orgId) {
        var available = views.list(resourceType.name(), currentUser, orgId);
        if (available == null || available.stream().noneMatch(view ->
                viewId.equals(view.getId()) && Boolean.TRUE.equals(view.getEnable()))) {
            throw new GenericException("当前列表视图已失效或不可用，请刷新页面或移除页面上下文后重试");
        }
    }

    /**
     * 复用本轮选定模型的偏好标记，准备请求时不写入用户偏好。
     */
    PreparedRun prepare(AgentChatRequest request, String conversationId, Key key, boolean streaming) {
        String currentUser = key.userId();
        String orgId = key.organizationId();
        validatePageView(request.getContext(), currentUser, orgId, userViewService);
        List<AgentRunMcpServer> mcpServers = CollectionUtils.isEmpty(request.getMcpIds())
                ? List.of() : agentMcpConfigService.resolveForRun(request.getMcpIds(), currentUser, orgId);
        AgentModel model = selectChatModel(request.getModelId(), currentUser, orgId);
        var run = AgentRunCreateRequest.from(
                        conversationId,
                        key.requestId(),
                        AgentMessageUtils.stripMcpRefs(request.getMessage()),
                        model,
                        resolveAttachments(request, orgId, conversationId, currentUser),
                        request.isProgress()).toBuilder()
                .richAnswer(streaming && request.isRichAnswer())
                .answerPreview(streaming && request.isAnswerPreview())
                .context(request.getContext())
                .mcpServers(mcpServers)
                .build();
        return new PreparedRun(run, AgentModelSelector.shouldRemember(model, request.getModelId()));
    }

    private AgentModel selectChatModel(String modelId, String currentUser, String orgId) {
        AgentModel model;
        try {
            model = agentModelSelector.selectForChat(currentUser, orgId, modelId);
        } catch (RuntimeException e) {
            log.atError().addArgument(() -> e.getClass().getSimpleName())
                    .log("[agent-chat] model selection failed type={}");
            throw new GenericException(Translator.get("agent.model.execution.load_failed"));
        }
        if (model == null) {
            throw new GenericException(Translator.get("agent.model.execution.required"));
        }
        return model;
    }

    /**
     * 仅保存实际采用的显式选择，写入失败不阻断本轮对话。
     */
    void rememberModel(PreparedRun prepared, Key key) {
        if (!prepared.rememberModel()) {
            return;
        }
        try {
            agentModelService.saveLastSelectedModel(
                    prepared.run().getModel().getId(), key.userId(), key.organizationId());
        } catch (RuntimeException e) {
            log.atWarn().addArgument(() -> e.getClass().getSimpleName())
                    .log("[agent-chat] save selected model failed type={}");
        }
    }

    private List<AgentRunAttachment> resolveAttachments(
            AgentChatRequest request, String orgId, String conversationId, String currentUser) {
        List<String> ids = new ArrayList<>();
        if (CollectionUtils.isNotEmpty(request.getAttachmentIds())) {
            ids.addAll(request.getAttachmentIds());
        }
        if (CollectionUtils.isNotEmpty(request.getPicIds())) {
            ids.addAll(request.getPicIds());
        }
        List<AgentRunAttachment> attachments = agentChatAttachmentService.resolveForRun(
                ids, orgId, conversationId, currentUser);
        return CollectionUtils.isEmpty(attachments) ? null : attachments;
    }

    record PreparedRun(AgentRunCreateRequest run, boolean rememberModel) {
    }
}
