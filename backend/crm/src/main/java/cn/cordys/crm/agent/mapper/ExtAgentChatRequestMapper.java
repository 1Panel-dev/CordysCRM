package cn.cordys.crm.agent.mapper;

import cn.cordys.crm.agent.domain.AgentChatArchive;
import cn.cordys.crm.agent.domain.AgentChatDispatch;
import cn.cordys.crm.agent.domain.AgentChatDispatch.Key;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface ExtAgentChatRequestMapper {

    void register(@Param("key") Key key, @Param("conversationId") String conversationId,
            @Param("input") String input, @Param("policy") String policy, @Param("now") long now,
            @Param("digest") String digest, @Param("row") AgentChatDispatch row);

    AgentChatDispatch find(@Param("key") Key key);

    List<AgentChatArchive> dueArchives(@Param("now") long now, @Param("limit") int limit);

    int claimArchive(@Param("item") AgentChatArchive item, @Param("next") long next);

    AgentChatArchive.Snapshot archiveInput(@Param("item") AgentChatArchive item, @Param("runId") String runId,
            @Param("next") long next);

    int claim(@Param("key") Key key, @Param("conversationId") String conversationId, @Param("now") long now,
            @Param("tokenHash") String tokenHash);

    int bind(@Param("key") Key key, @Param("conversationId") String conversationId,
            @Param("version") long version, @Param("runId") String runId, @Param("now") long now);

    int reject(@Param("key") Key key, @Param("conversationId") String conversationId,
            @Param("version") long version, @Param("now") long now);

    void cancel(@Param("key") Key key, @Param("now") long now);

    int archive(@Param("key") Key key, @Param("conversationId") String conversationId,
            @Param("runId") String runId, @Param("now") long now);

    int forgetConversation(@Param("organizationId") String organizationId, @Param("userId") String userId,
            @Param("conversationId") String conversationId, @Param("now") long now);
}
