package cn.cordys.crm.agent.constants;

/**
 * 模型执行场景。
 */
public enum AgentExecutionScene {

    /**
     * 对话场景
     */
    CHAT,

    /**
     * AI 内容解读场景(智慧工作台)
     */
    AI_SUMMARY,

    /**
     * 数据概览场景(智慧工作台)
     */
    DATA_OVERVIEW,

    /**
     * Cron 自然语言解析场景
     */
    CRON_PARSE,

    /**
     * 通用任务场景(cron 任务、事件扫描任务等后台全局任务统一入口)。
     */
    GENERAL_TASK
}
