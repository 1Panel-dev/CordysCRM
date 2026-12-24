package cn.cordys.crm.system.excel.constants;

import lombok.Getter;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * @author wx
 */

public enum UserImportFiled {

    EMPLOYEE_ID("employeeId", "工号", "Employee id"),
    NAME("name", "姓名", "Name"),
    GENDER("gender", "性别", "Gender"),
    DEPARTMENT("department", "部门", "Department"),
    POSITION("position", "职位", "Position"),
    PHONE("phone", "手机号", "Phone"),
    EMAIL("email", "邮箱", "Email"),
    SUPERVISOR("supervisor", "直属上级", "Supervisor"),
    WORK_CITY("workCity", "工作城市", "Work City"),
    EMPLOYEE_TYPE("employeeType", "员工类型", "Employee type");

    @Getter
    private final Map<Locale, String> filedLangMap;
    @Getter
    private final String value;

    UserImportFiled(String value, String zn, String us) {
        this.filedLangMap = new HashMap<>();
        filedLangMap.put(Locale.SIMPLIFIED_CHINESE, zn);
        filedLangMap.put(Locale.US, us);
        this.value = value;
    }

    public boolean containsHead(String head) {
        return filedLangMap.containsValue(head);
    }
}
