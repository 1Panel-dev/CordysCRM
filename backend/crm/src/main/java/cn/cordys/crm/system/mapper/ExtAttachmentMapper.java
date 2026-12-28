package cn.cordys.crm.system.mapper;

import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface ExtAttachmentMapper {

    /**
     * 通过附件名称获取附件ID列表
     *
     * @param names 名称列表
     * @return 附件ID列表
     */
    List<String> getAttachmentIdsByNames(List<String> names);

    List<String> selectNameByIds(List<String> ids);

    boolean existsOwnedAgentConversation(@Param("conversationId") String conversationId,
            @Param("userId") String userId, @Param("orgId") String orgId);
}
