package cn.cordys.crm.lead.constants;

import org.apache.commons.lang3.Strings;

/**
 * @author jianxing
 */
public enum LeadStatus {

    /**
     * 新建
     */
    NEW("NEW", "新建"),
    /**
     * 跟进中
     */
    FOLLOWING("FOLLOWING", "跟进中"),
    /**
     * 感兴趣
     */
    INTERESTED("INTERESTED", "感兴趣"),
    /**
     * 成功
     */
    SUCCESS("SUCCESS", "成功"),
    /**
     * 失败
     */
    FAIL("FAIL", "失败");

    private final String key;
    private final String name;

    LeadStatus(String key, String name) {
        this.key = key;
        this.name = name;
    }

    public static String getByKey(String key) {
        for (LeadStatus status : LeadStatus.values()) {
            if (Strings.CS.equals(key, status.key)) {
                return status.name;
            }
        }
        return null;
    }

    public String getKey() {
        return key;
    }

    public String getName() {
        return name;
    }
}
