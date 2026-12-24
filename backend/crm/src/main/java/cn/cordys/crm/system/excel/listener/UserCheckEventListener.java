package cn.cordys.crm.system.excel.listener;

import cn.cordys.common.dto.BaseTreeNode;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.system.excel.ExcelHeaderMapping;
import cn.cordys.crm.system.excel.domain.UserExcelData;
import cn.cordys.crm.system.excel.domain.UserExcelDataFactory;
import cn.cordys.crm.system.service.DepartmentService;
import cn.cordys.crm.system.service.OrganizationUserService;
import cn.cordys.excel.domain.ExcelErrData;
import cn.cordys.excel.utils.ExcelValidateHelper;
import cn.idev.excel.context.AnalysisContext;
import cn.idev.excel.event.AnalysisEventListener;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * 预检用户导入文件。按行完成基础校验和业务校验，当前监听器只用已通过的行判断重复。
 */
@Slf4j
public class UserCheckEventListener extends AnalysisEventListener<Map<Integer, String>> {

    protected static final int NAME_LENGTH = 255;
    protected static final int PHONE_LENGTH = 20;
    protected static final String ERROR_MSG_SEPARATOR = ";";
    private static final String EMAIL_REGEX =
            "^[a-zA-Z0-9_+&*-]+(?:\\.[a-zA-Z0-9_+&*-]+)*@(?:[a-zA-Z0-9-]+\\.)+[a-zA-Z]{2,7}$";
    private static final String PHONE_REGEX = "^1[0-9]\\d{9}$";
    private static final Pattern EMAIL_PATTERN = Pattern.compile(EMAIL_REGEX);
    private static final Pattern PHONE_PATTERN = Pattern.compile(PHONE_REGEX);
    private static final Map<String, BiConsumer<UserExcelData, String>> FIELD_SETTERS = new HashMap<>();

    static {
        FIELD_SETTERS.put("employeeId", UserExcelData::setEmployeeId);
        FIELD_SETTERS.put("name", UserExcelData::setName);
        FIELD_SETTERS.put("gender", UserExcelData::setGender);
        FIELD_SETTERS.put("department", UserExcelData::setDepartment);
        FIELD_SETTERS.put("position", UserExcelData::setPosition);
        FIELD_SETTERS.put("phone", UserExcelData::setPhone);
        FIELD_SETTERS.put("email", UserExcelData::setEmail);
        FIELD_SETTERS.put("supervisor", UserExcelData::setSupervisor);
        FIELD_SETTERS.put("workCity", UserExcelData::setWorkCity);
        FIELD_SETTERS.put("employeeType", UserExcelData::setEmployeeType);
    }

    @Getter
    protected final List<UserExcelData> list = new ArrayList<>();
    @Getter
    protected final List<ExcelErrData> errList = new ArrayList<>();
    protected final ExcelHeaderMapping headerMapping;
    protected final List<BaseTreeNode> departmentTree;
    protected final OrganizationUserService organizationUserService;
    private Map<Integer, String> headMap;

    public UserCheckEventListener(Class<?> clazz, String orgId) {
        this.headerMapping = new ExcelHeaderMapping(clazz);
        DepartmentService departmentService = CommonBeanFactory.getBean(DepartmentService.class);
        this.organizationUserService = CommonBeanFactory.getBean(OrganizationUserService.class);
        this.departmentTree = Objects.requireNonNull(departmentService).getTree(orgId);
    }

    @Override
    public void invokeHeadMap(Map<Integer, String> headMap, AnalysisContext context) {
        this.headMap = headMap;
        try {
            genExcelHeadToFieldNameDicAndGetNotRequiredFields();
        } catch (NoSuchFieldException e) {
            log.error(e.getMessage(), e);
        }
        if (headMap != null) {
            headerMapping.applyTo(headMap);
        }
        super.invokeHeadMap(headMap, context);
    }

    @Override
    public void invoke(Map<Integer, String> data, AnalysisContext analysisContext) {
        if (headMap == null) {
            throw new GenericException(Translator.get("user_import_table_header_missing"));
        }
        Integer rowIndex = analysisContext.readRowHolder().getRowIndex();
        if (rowIndex >= 3) {
            UserExcelData userExcelData = parseDataToModel(data);
            processRow(rowIndex, userExcelData);
        }
    }

    @Override
    public void doAfterAllAnalysed(AnalysisContext analysisContext) {
        // no-op
    }

    /**
     * 仅基础校验通过后再查库。错误信息使用 Excel 行号，错误记录保留原始行下标。
     */
    protected void processRow(Integer rowIndex, UserExcelData userExcelData) {
        StringBuilder errMsg;
        try {
            errMsg = new StringBuilder(ExcelValidateHelper.validateEntity(userExcelData));
            if (errMsg.isEmpty()) {
                validate(userExcelData, errMsg);
            }
        } catch (NoSuchFieldException e) {
            errMsg = new StringBuilder(Translator.get("parse_data_error"));
            log.error(e.getMessage(), e);
        }

        if (!errMsg.isEmpty()) {
            ExcelErrData excelErrData = new ExcelErrData(rowIndex,
                    Translator.get("number")
                            .concat(StringUtils.SPACE)
                            .concat(String.valueOf(rowIndex + 1)).concat(StringUtils.SPACE)
                            .concat(Translator.get("row"))
                            .concat(Translator.get("error"))
                            .concat("：")
                            .concat(errMsg.toString()));
            errList.add(excelErrData);
        } else {
            list.add(userExcelData);
        }
    }

    /**
     * 校验顺序决定同一行的错误展示顺序，预检保留原始字段值。
     */
    public void validate(UserExcelData data, StringBuilder errMsg) {
        validateName(data, errMsg);
        validatePhone(data, errMsg);
        validateEmail(data, errMsg);
        validateDepartment(data, errMsg);
        validateLength(data, errMsg);
    }

    private void validateLength(UserExcelData data, StringBuilder errMsg) {
        String employeeId = data.getEmployeeId();
        if (StringUtils.isNotBlank(employeeId) && employeeId.length() > NAME_LENGTH) {
            errMsg.append(Translator.get("employee_length")).append(ERROR_MSG_SEPARATOR);
        }

        String position = data.getPosition();
        if (StringUtils.isNotBlank(position) && position.length() > NAME_LENGTH) {
            errMsg.append(Translator.get("position_length")).append(ERROR_MSG_SEPARATOR);
        }
    }

    protected void validateDepartment(UserExcelData data, StringBuilder errMsg) {
        String departments = data.getDepartment();
        if (StringUtils.isNotEmpty(departments) && CollectionUtils.isNotEmpty(departmentTree)) {
            String topDepartment = departments.split("/")[0];
            BaseTreeNode root = departmentTree.getFirst();
            if (root == null || !Strings.CI.equals(root.getName(), topDepartment)) {
                errMsg.append(Translator.get("top_department_not_exist")).append(ERROR_MSG_SEPARATOR);
            }
        }
    }

    /**
     * 预检仅跳过缺失值，正式导入还需跳过由基础校验处理的空白值。
     */
    protected boolean skipContactValidation(String value) {
        return value == null;
    }

    private void validateEmail(UserExcelData data, StringBuilder errMsg) {
        String email = data.getEmail();
        if (skipContactValidation(email)) {
            return;
        }
        if (!EMAIL_PATTERN.matcher(email).matches()) {
            errMsg.append(Translator.get("email_format_error")).append(ERROR_MSG_SEPARATOR);
        }
        if (organizationUserService.checkEmail(email)) {
            errMsg.append(Translator.get("email.exist")).append(ERROR_MSG_SEPARATOR);
        }
        checkDuplicate(email, UserExcelData::getEmail, "email.repeat", errMsg);
    }

    private void validatePhone(UserExcelData data, StringBuilder errMsg) {
        String phone = data.getPhone();
        if (skipContactValidation(phone)) {
            return;
        }
        if (phone.length() > PHONE_LENGTH) {
            errMsg.append(Translator.get("phone_length")).append(ERROR_MSG_SEPARATOR);
        }
        if (organizationUserService.checkPhone(phone)) {
            errMsg.append(Translator.get("phone.exist")).append(ERROR_MSG_SEPARATOR);
        }
        if (!PHONE_PATTERN.matcher(phone).matches()) {
            errMsg.append(Translator.get("import_phone_validate")).append(ERROR_MSG_SEPARATOR);
        }
        checkDuplicate(phone, UserExcelData::getPhone, "phone.repeat", errMsg);
    }

    private void checkDuplicate(String value, Function<UserExcelData, String> field, String messageKey,
            StringBuilder errMsg) {
        for (UserExcelData previous : list) {
            if (Strings.CI.equals(field.apply(previous), value)) {
                errMsg.append(Translator.get(messageKey)).append(value).append(ERROR_MSG_SEPARATOR);
                break;
            }
        }
    }

    private void validateName(UserExcelData data, StringBuilder errMsg) {
        String name = data.getName();
        if (name != null && name.length() > NAME_LENGTH) {
            errMsg.append(Translator.get("name_length")).append(ERROR_MSG_SEPARATOR);
        }
    }

    private UserExcelData parseDataToModel(Map<Integer, String> row) {
        UserExcelData data = new UserExcelDataFactory().getUserExcelDataLocal();
        for (Map.Entry<Integer, String> headEntry : headMap.entrySet()) {
            String field = headEntry.getValue();
            if (StringUtils.isBlank(field)) {
                continue;
            }
            String raw = row.get(headEntry.getKey());
            String value = Objects.toString(raw, StringUtils.EMPTY);

            BiConsumer<UserExcelData, String> setter = FIELD_SETTERS.get(resolveFieldName(field));
            if (setter != null) {
                setter.accept(data, value);
            }
        }
        return data;
    }

    protected String resolveFieldName(String field) {
        return field;
    }

    public void genExcelHeadToFieldNameDicAndGetNotRequiredFields() throws NoSuchFieldException {
        headerMapping.readFields();
    }
}
