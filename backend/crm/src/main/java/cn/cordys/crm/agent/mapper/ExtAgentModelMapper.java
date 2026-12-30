package cn.cordys.crm.agent.mapper;

import cn.cordys.common.dto.OptionDTO;
import cn.cordys.crm.agent.domain.AgentModel;
import cn.cordys.crm.agent.dto.AgentModelChatCandidate;
import cn.cordys.crm.agent.dto.AgentModelDailyTotal;
import cn.cordys.crm.agent.dto.AgentModelOption;
import cn.cordys.crm.agent.dto.AgentModelPageRequest;
import cn.cordys.crm.agent.dto.AgentModelResponse;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Set;

public interface ExtAgentModelMapper {

    int markApiKeyMigration();

    /**
     * 只锁定未加密的模型密钥，避免已加密的值映射为实体后被自动解密。
     */
    List<AgentModel> selectLegacyApiKeysForUpdate(@Param("prefix") String prefix);

    int updateEncryptedApiKey(@Param("id") String id, @Param("encryptedKey") String encryptedKey);

    /**
     * 查询当前组织下启用的系统模型选项。
     */
    List<OptionDTO> getEnableOptions(@Param("orgId") String orgId);

    /**
     * 查询模型集合
     */
    List<AgentModelResponse> list(@Param("request") AgentModelPageRequest request,
            @Param("orgId") String orgId,
            @Param("userId") String userId,
            @Param("scope") String scope);

    /**
     * 更新模型的每日调用限制，允许将限制更新为 null。
     */
    int updateDailyLimits(@Param("model") AgentModel model);

    /**
     * 按模型ID集合汇总当日用量(模型 → 当日 total_tokens 合计)
     *
     * @param modelIds  模型ID集合
     * @param orgId     组织ID
     * @param startTime 当日 0 点(包含),毫秒
     * @param endTime   次日 0 点(不包含),毫秒
     */
    List<AgentModelDailyTotal> sumDailyTotalByModelIds(@Param("modelIds") List<String> modelIds,
            @Param("orgId") String orgId,
            @Param("startTime") Long startTime,
            @Param("endTime") Long endTime);

    /**
     * 查询当前用户可用于对话的系统和个人模型选项。
     */
    List<AgentModelOption> getChatOptions(@Param("orgId") String orgId, @Param("userId") String userId);

    /**
     * 传入模型 ID 时优先选择该模型，否则仅返回当前用户已保存的有效偏好。
     */
    AgentModelChatCandidate selectChatModel(@Param("orgId") String orgId, @Param("userId") String userId,
            @Param("modelId") String modelId);

    /**
     * 仅查询本组织的系统模型 ID，保留策略中暂时停用的候选，不读取密钥。
     */
    Set<String> selectStrategyModelIds(@Param("orgId") String orgId, @Param("ids") Set<String> ids);

    /**
     * 日志可显示已停用模型的名称，不读取密钥。
     */
    List<OptionDTO> selectSystemModelNames(@Param("orgId") String orgId, @Param("ids") Set<String> ids);

    /**
     * 优先按配置顺序取首个有效系统模型，未命中时按创建时间选择。
     */
    AgentModel selectSystemModel(@Param("orgId") String orgId, @Param("priority") List<String> priority);

    /**
     * 保存当前用户最后一次对话选中的模型ID。
     */
    void saveLastSelectedModel(@Param("orgId") String orgId,
            @Param("userId") String userId,
            @Param("modelId") String modelId,
            @Param("updateTime") Long updateTime);

    int updateEnabled(@Param("id") String id, @Param("orgId") String orgId, @Param("enable") boolean enable,
            @Param("userId") String userId, @Param("updateTime") long updateTime);
}
