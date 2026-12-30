package cn.cordys.crm.agent.constants;

/**
 * Agent 行动建议/审核记录共用状态。
 */
public enum AgentActionStatus {

    /**
     * 待确认（入库初始状态，列表只展示该状态）
     */
    PENDING,

    /**
     * 已确认（提交/确认成功执行后）
     */
    CONFIRMED,

    /**
     * 已遗弃（忽略/拒绝后）
     */
    ABANDONED
}
