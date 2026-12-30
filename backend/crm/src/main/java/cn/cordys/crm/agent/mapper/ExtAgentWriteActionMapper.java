package cn.cordys.crm.agent.mapper;

import cn.cordys.crm.agent.domain.AgentChatDispatch.Key;
import cn.cordys.crm.agent.domain.AgentWriteAction;
import cn.cordys.crm.agent.dto.AgentActionRequest;
import com.fasterxml.jackson.annotation.JsonInclude;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface ExtAgentWriteActionMapper {

    Long lockDispatch(@Param("key") Key key, @Param("input") AgentActionRequest input,
            @Param("tokenHash") String tokenHash);

    AgentWriteAction proposal(@Param("seq") long seq, @Param("proposalId") String proposalId);

    AgentWriteAction find(@Param("dialog") String dialog, @Param("user") String user, @Param("org") String org);

    Preview preview(@Param("dialog") String dialog, @Param("user") String user, @Param("org") String org,
            @Param("runId") String runId, @Param("id") String id, @Param("version") int version,
            @Param("expires") long expires, @Param("now") long now);

    void register(@Param("seq") long seq, @Param("input") AgentActionRequest input,
            @Param("id") String id, @Param("digest") String digest, @Param("now") long now,
            @Param("expires") long expires);

    void insertItems(@Param("id") String id, @Param("items") List<Item> items);

    int decide(@Param("action") AgentWriteAction action, @Param("decision") String decision, @Param("now") long now);

    int claimDelivery(@Param("id") String id, @Param("now") long now);

    void delivered(@Param("id") String id, @Param("now") long now);

    List<AgentWriteAction> due(@Param("now") long now);

    List<Receipt> receipts(@Param("id") String id, @Param("user") String user, @Param("org") String org);

    /**
     * 单列也使用构造映射，避免 MyBatis 直接按标量 String 取值而跳过解压。
     */
    record Preview(String content) {
        @Override
        public String toString() {
            return "Preview[内容已隐藏]";
        }
    }

    record Item(int index, String tool, String module, String proofHash, String arguments, String versions) {
        @Override
        public String toString() {
            return tool;
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Receipt(int item, String targetId, String recordId, long submittedAt) {
    }
}
