package cn.cordys.common.uid.utils;

/**
 * 提供对空值友好的枚举名称转换。
 */
public abstract class EnumUtils {

    /**
     * Null-safe valueOf function
     */
    public static <T extends Enum<T>> T valueOf(Class<T> enumType, String name) {
        if (name == null) {
            return null;
        }

        return Enum.valueOf(enumType, name);
    }
}
