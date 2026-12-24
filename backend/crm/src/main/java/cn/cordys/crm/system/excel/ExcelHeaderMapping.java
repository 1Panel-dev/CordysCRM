package cn.cordys.crm.system.excel;

import cn.idev.excel.annotation.ExcelProperty;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;

/**
 * 按本次导入所选语言模板映射表头。每个监听器独立持有映射，避免不同模板互相覆盖。
 */
public final class ExcelHeaderMapping {
    private final Class<?> dataClass;
    private final Map<String, String> fields = new HashMap<>();

    public ExcelHeaderMapping(Class<?> dataClass) {
        this.dataClass = dataClass;
    }

    /**
     * 只读取模板自身声明的列，多级表头沿用无分隔符拼接的匹配方式。
     */
    public void readFields() {
        for (Field field : dataClass.getDeclaredFields()) {
            ExcelProperty property = field.getAnnotation(ExcelProperty.class);
            if (property != null) {
                fields.put(String.join("", property.value()), field.getName());
            }
        }
    }

    /**
     * 原地替换识别到的列，保留未知表头交由业务监听器处理。
     */
    public void applyTo(Map<Integer, String> headers) {
        for (Map.Entry<Integer, String> entry : headers.entrySet()) {
            String field = fields.get(entry.getValue());
            if (field != null) {
                entry.setValue(field);
            }
        }
    }

    public String resolve(String header) {
        return fields.getOrDefault(header, header);
    }
}
