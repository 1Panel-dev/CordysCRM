package cn.cordys.common.constants;

import java.util.Locale;

/**
 * 部门来源类型
 */
public enum ThirdConfigTypeConstants {

    /**
     * 本地
     */
    INTERNAL,
    /**
     * 企业微信
     */
    WECOM,
    /**
     * 钉钉
     */
    DINGTALK,
    /**
     * 飞书
     */
    LARK,
    /**
     * DE
     */
    DE,
    /**
     * maxKB
     */
    MAXKB,
    /**
     * tender
     */
    TENDER,
    /**
     * 企查查
     */
    QCC;

    public static ThirdConfigTypeConstants fromString(String type) {
        try {
            return ThirdConfigTypeConstants.valueOf(type.toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            return null;
        }
    }

}
