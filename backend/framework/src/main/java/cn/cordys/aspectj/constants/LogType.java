package cn.cordys.aspectj.constants;

/**
 * 操作日志类型枚举类。
 * 用于定义不同操作的日志类型，便于日志分类和处理。
 */
public final class LogType {
    public static final String SELECT = "SELECT";
    /**
     * 添加操作
     */
    public static final String ADD = "ADD";
    /**
     * 删除操作
     */
    public static final String DELETE = "DELETE";
    /**
     * 更新操作
     */
    public static final String UPDATE = "UPDATE";
    /**
     * 移入公海
     */
    public static final String MOVE_TO_CUSTOMER_POOL = "MOVE_TO_CUSTOMER_POOL";
    /**
     * 同步
     */
    public static final String SYNC = "SYNC";
    /**
     * 领取
     */
    public static final String PICK = "PICK";
    /**
     * 分配
     */
    public static final String ASSIGN = "ASSIGN";
    /**
     * 取消
     */
    public static final String CANCEL = "CANCEL";
    /**
     * 添加用户
     */
    public static final String ADD_USER = "ADD_USER";
    /**
     * 移除用户
     */
    public static final String REMOVE_USER = "REMOVE_USER";
    /**
     * 导出
     */
    public static final String EXPORT = "EXPORT";
    /**
     * 合并
     */
    public static final String MERGE = "MERGE";

    /**
     * 审核
     */
    public static final String APPROVAL = "APPROVAL";

    /**
     * 作废
     */
    public static final String VOIDED = "VOIDED";
    /**
     * 冻结
     */
    public static final String FREEZE = "FREEZE";

    /**
     * 解冻
     */
    public static final String UNFREEZE = "UNFREEZE";

    /**
     * 下载
     */
    public static final String DOWNLOAD = "DOWNLOAD";

    private LogType() {
        // 私有构造函数防止实例化
    }
}
