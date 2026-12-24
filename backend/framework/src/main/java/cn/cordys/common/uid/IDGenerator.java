package cn.cordys.common.uid;

import cn.cordys.common.uid.impl.DefaultUidGenerator;
import cn.cordys.common.util.CommonBeanFactory;

/**
 * IDGenerator 用于生成唯一的 ID。
 * 以字符串形式返回生成的 ID。
 */
public class IDGenerator {

    // 默认的 UID 生成器实例
    private static final DefaultUidGenerator DEFAULT_UID_GENERATOR;

    static {
        // 从 CommonBeanFactory 获取 DefaultUidGenerator 实例
        DEFAULT_UID_GENERATOR = CommonBeanFactory.getBean(DefaultUidGenerator.class);
    }

    /**
     * 生成一个唯一的字符串 ID。
     *
     * @return 唯一的字符串 ID
     */
    public static String nextStr() {
        return String.valueOf(DEFAULT_UID_GENERATOR.getUID());
    }
}
