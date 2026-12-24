package cn.cordys.crm.system.excel.listener;

import cn.cordys.common.util.Translator;
import cn.cordys.crm.system.excel.domain.UserExcelData;
import cn.idev.excel.context.AnalysisContext;
import lombok.Getter;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 正式导入在用户预检的基础上转换字段并分批保存，部门映射在本次导入的各批之间共享。
 */
public class UserImportEventListener extends UserCheckEventListener {

    protected static final int BATCH_COUNT = 1000;
    private final String operatorId;
    private final String orgId;
    private final Map<String, String> departmentMap = new HashMap<>();
    @Getter
    private int successCount;

    public UserImportEventListener(Class<?> clazz, String operatorId, String orgId) {
        super(clazz, orgId);
        this.operatorId = operatorId;
        this.orgId = orgId;
    }

    @Override
    public void invokeHeadMap(Map<Integer, String> headMap, AnalysisContext context) {
        // 先更新监听器的表头，解析失败后也不能沿用上一次的列映射。
        super.invokeHeadMap(headMap, context);
        Objects.requireNonNull(headMap);
    }

    @Override
    protected String resolveFieldName(String field) {
        return headerMapping.resolve(field);
    }

    @Override
    protected void processRow(Integer rowIndex, UserExcelData userExcelData) {
        super.processRow(rowIndex, userExcelData);
        if (list.size() > BATCH_COUNT) {
            saveData();
        }
    }

    @Override
    public void doAfterAllAnalysed(AnalysisContext analysisContext) {
        saveData();
    }

    /**
     * 只有整批写入成功后才累计成功数并清空待导入行，错误列表保留到文件读取结束。
     */
    private void saveData() {
        if (!list.isEmpty()) {
            organizationUserService.saveImportData(list, departmentTree, departmentMap, operatorId, orgId);
            successCount += list.size();
            list.clear();
        }
    }

    @Override
    public void validate(UserExcelData data, StringBuilder errMsg) {
        super.validate(data, errMsg);
        handleGender(data);
        handleEmployeeType(data);
    }

    @Override
    protected boolean skipContactValidation(String value) {
        return StringUtils.isBlank(value);
    }

    @Override
    protected void validateDepartment(UserExcelData data, StringBuilder errMsg) {
        String departments = data.getDepartment();
        if (StringUtils.isNotEmpty(departments)) {
            String topDepartment = departments.split("/")[0];
            if (!Strings.CI.equals(departmentTree.getFirst().getName(), topDepartment)) {
                errMsg.append(Translator.get("top_department_not_exist")).append(ERROR_MSG_SEPARATOR);
            }
        } else {
            data.setDepartment(departmentTree.getFirst().getName());
        }
    }

    private void handleEmployeeType(UserExcelData data) {
        if (StringUtils.isNotEmpty(data.getEmployeeType())) {
            if (Strings.CI.equals(data.getEmployeeType(), Translator.get("formal"))) {
                data.setEmployeeType("formal");
            } else if (Strings.CI.equals(data.getEmployeeType(), Translator.get("internship"))) {
                data.setEmployeeType("internship");
            } else if (Strings.CI.equals(data.getEmployeeType(), Translator.get("outsourcing"))) {
                data.setEmployeeType("outsourcing");
            } else {
                data.setEmployeeType(null);
            }
        }
    }

    private void handleGender(UserExcelData data) {
        if (StringUtils.isNotEmpty(data.getGender())) {
            if (data.getGender().equals(Translator.get("man"))) {
                data.setGender("false");
            } else if (data.getGender().equals(Translator.get("woman"))) {
                data.setGender("true");
            } else {
                data.setGender(null);
            }
        }
    }
}
