package cn.cordys.crm.agent.mapper;

import cn.cordys.crm.agent.domain.AgentConversation;
import cn.cordys.crm.agent.domain.AgentMessage;
import cn.cordys.crm.agent.dto.AgentConversationQueryRequest;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface ExtAgentConversationMapper {

    void insertConversationIfAbsent(AgentConversation conversation);

    String lockConversation(@Param("conversationId") String conversationId,
            @Param("userId") String userId,
            @Param("organizationId") String organizationId);

    boolean hasAssistantMessage(@Param("conversationId") String conversationId,
            @Param("userId") String userId,
            @Param("organizationId") String organizationId,
            @Param("runId") String runId);

    List<AgentMessage> selectSavedRequests(@Param("ids") List<String> ids,
            @Param("userId") String userId,
            @Param("organizationId") String organizationId);

    AgentConversation selectConversation(@Param("conversationId") String conversationId,
            @Param("userId") String userId,
            @Param("organizationId") String organizationId);

    List<AgentMessage> selectMessages(@Param("conversationId") String conversationId,
            @Param("organizationId") String organizationId);

    String previousFeedbackReasons(@Param("conversationId") String conversationId,
            @Param("userId") String userId,
            @Param("organizationId") String organizationId,
            @Param("registrationSeq") long registrationSeq);

    void deleteMessages(@Param("conversationId") String conversationId,
            @Param("organizationId") String organizationId);

    List<AgentConversation> list(@Param("request") AgentConversationQueryRequest request,
            @Param("userId") String userId,
            @Param("orgId") String orgId);

    /**
     * 记录点赞/点踩：按 runId 更新当前用户某条会话中助手消息的评价。
     */
    int updateMessageHelpful(@Param("runId") String runId,
            @Param("helpful") Boolean helpful,
            @Param("reasons") String reasons,
            @Param("description") String description,
            @Param("now") long now,
            @Param("userId") String userId,
            @Param("organizationId") String organizationId);
}
