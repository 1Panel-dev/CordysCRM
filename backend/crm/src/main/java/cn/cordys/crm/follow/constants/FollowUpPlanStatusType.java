package cn.cordys.crm.follow.constants;

import cn.cordys.common.util.Translator;
import lombok.Getter;
import org.apache.commons.lang3.StringUtils;

import java.util.Locale;

/**
 * 跟进计划状态
 * <p>
 * 状态由主表存储，导出时单独转换为当前语言的名称。
 */
@Getter
public enum FollowUpPlanStatusType {

    /**
     * 未开始
     */
    PREPARED("common.notStarted"),
    /**
     * 进行中
     */
    UNDERWAY("common.inProgress"),
    /**
     * 已完成
     */
    COMPLETED("common.completed"),
    /**
     * 已取消
     */
    CANCELLED("common.canceled");

    /**
     * 状态名称的国际化 Key
     */
    private final String i18nKey;

    FollowUpPlanStatusType(String i18nKey) {
        this.i18nKey = i18nKey;
    }

    /**
     * 状态值 => 当前语言下的状态名称
     *
     * @param value      状态值
     * @param locale     语言环境
     * @param defaultVal 无法解析时的返回值
     * @return 状态名称
     */
    public static String labelOf(String value, Locale locale, String defaultVal) {
        FollowUpPlanStatusType type;
        try {
            type = StringUtils.isBlank(value) ? null : FollowUpPlanStatusType.valueOf(value);
        } catch (IllegalArgumentException e) {
            type = null;
        }
        if (type == null) {
            return defaultVal;
        }
        return Translator.get(type.getI18nKey(), locale != null ? locale : Locale.getDefault(), defaultVal);
    }
}
