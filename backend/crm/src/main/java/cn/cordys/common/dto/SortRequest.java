package cn.cordys.common.dto;

import cn.cordys.common.utils.SqlInjectionChecker;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import java.util.Locale;

/**
 * @author jianxing
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SortRequest {

    @Schema(description = "排序字段")
    private String name;

    @Schema(description = "排序类型(asc/desc)")
    private String type;

    public static String camelToUnderline(String camelCase) {
        if (camelCase == null || camelCase.isEmpty()) {
            return camelCase;
        }

        // 使用正则表达式将驼峰转换为下划线
        String underline = camelCase.replaceAll("([A-Z])", "_$1").toLowerCase(Locale.ROOT);

        // 如果开头有下划线，去掉
        if (underline.startsWith("_")) {
            underline = underline.substring(1);
        }

        return underline;
    }

    public String getName() {
        if (name == null || !name.matches("^[A-Za-z0-9]+$")) {
            return "1";
        }
        if (SqlInjectionChecker.containsSqlInjectionRisk(name)) {
            return "1";
        }
        return camelToUnderline(name);
    }

    public String getType() {
        if (Strings.CI.equals(type, "asc")) {
            return "asc";
        } else {
            return "desc";
        }
    }

    /**
     * mapper 中调用
     */
    public boolean valid() {
        return StringUtils.isNotBlank(name) && !SqlInjectionChecker.containsSqlInjectionRisk(name);
    }
}
