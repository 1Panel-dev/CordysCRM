package cn.cordys.crm.agent.mapper;

import cn.cordys.crm.agent.dto.AgentFeedbackQueryRequest;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.cursor.Cursor;

import java.util.List;

public interface ExtAgentFeedbackMapper {

    List<Row> page(@Param("request") AgentFeedbackQueryRequest request, @Param("orgId") String orgId,
            @Param("includeTitle") boolean includeTitle);

    Cursor<Row> export(@Param("request") AgentFeedbackQueryRequest request, @Param("orgId") String orgId,
            @Param("includeTitle") boolean includeTitle);

    List<ReasonCount> stats(@Param("request") AgentFeedbackQueryRequest request, @Param("orgId") String orgId);

    Turn detail(@Param("id") String id, @Param("orgId") String orgId);

    record Row(String id, long feedbackTime, String userName, String reasonCodes, String description,
               String modelName, String conversationTitle) {
    }

    record ReasonCount(String reasonCodes, long count) {
    }

    record Turn(String question, String answer) {
    }
}
