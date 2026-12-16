package cn.cordys.crm.system.service;

import cn.cordys.common.dto.JsonDifferenceDTO;
import cn.cordys.common.util.Translator;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.Strings;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
@Transactional(rollbackFor = Exception.class)
public class OrganizationLogService extends BaseModuleLogService {
    @Resource
    private DepartmentService departmentService;
    @Resource
    private OrganizationUserService organizationUserService;

    private void handRoleValueName(JsonDifferenceDTO differ) {
        differ.setOldValueName(resolveRoleNames(differ.getOldValue()));
        differ.setNewValueName(resolveRoleNames(differ.getNewValue()));
    }

    private static List<String> resolveRoleNames(Object value) {
        if (!(value instanceof List<?> list)) {
            return new ArrayList<>();
        }

        List<String> result = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> map)) {
                continue;
            }

            Object nameValue = map.get("name");
            if (nameValue == null) {
                continue;
            }

            result.add(resolveRoleName(nameValue.toString()));
        }
        return result;
    }

    private static String resolveRoleName(String roleKey) {
        return switch (roleKey) {
        case "org_admin" -> Translator.get("role.org_admin");
        case "sales_manager" -> Translator.get("role.sales_staff");
        case "role.sales_manager" -> Translator.get("role.sales_manager");
        default -> roleKey;
        };
    }

    @Override
    public List<JsonDifferenceDTO> handleLogField(List<JsonDifferenceDTO> differences, String orgId) {
        differences.forEach(differ -> {
            if (Strings.CS.equals(differ.getColumnName(), "roles")) {
                handRoleValueName(differ);
            }

            if (Strings.CS.equals(differ.getColumnName(), "commander")) {
                setUserFieldName(differ);
            }

            if (Strings.CS.equals(differ.getColumnName(), "departmentId")) {
                setDepartmentName(differ);
            }

            if (Strings.CS.equals(differ.getColumn(), "supervisorId")) {
                setSupervisorName(differ);
            }

            if (Strings.CS.equals(differ.getColumn(), "enable")) {
                differ.setColumnName(Translator.get("log.enable"));
                differ.setOldValueName(toEnableText(differ.getOldValue()));
                differ.setNewValueName(toEnableText(differ.getNewValue()));
            }

            if (Strings.CS.equals(differ.getColumn(), "gender")) {
                differ.setOldValueName(Boolean.parseBoolean(differ.getOldValueName().toString())
                        ? Translator.get("woman") : Translator.get("man"));
                differ.setNewValueName(Boolean.parseBoolean(differ.getNewValueName().toString())
                        ? Translator.get("woman") : Translator.get("man"));
            }

            if (Strings.CS.equals(differ.getColumn(), "employeeType")) {
                differ.setOldValueName(Translator.get(differ.getOldValue().toString()));
                differ.setNewValueName(Translator.get(differ.getNewValue().toString()));
            }

            if (Strings.CS.equals(differ.getColumn(), "name")) {
                setName(differ);
            }

            if (Strings.CS.equals(differ.getColumn(), "phone")) {
                setName(differ);
            }
            if (Strings.CS.equals(differ.getColumn(), "email")) {
                setName(differ);
            }

            if (Strings.CS.equals(differ.getColumn(), "syncEnable")) {
                differ.setColumnName(Translator.get("sync_enable"));
                if (differ.getOldValue() != null) {
                    differ.setOldValueName(differ.getOldValue().toString());
                }
                differ.setNewValueName(differ.getNewValue().toString());
            }
            if (Strings.CS.equals(differ.getColumn(), "syncScope")) {
                differ.setColumnName(Translator.get("sync_scope"));
                if (differ.getOldValue() != null) {
                    differ.setOldValueName(differ.getOldValue().toString());
                }
                differ.setNewValueName(differ.getNewValue().toString());
            }

            if (Strings.CS.equals(differ.getColumn(), "syncCycle")) {
                differ.setColumnName(Translator.get("syn_cycle"));
                if (differ.getOldValue() != null) {
                    differ.setOldValueName(Translator.get(differ.getOldValue().toString()));
                }
                differ.setNewValueName(Translator.get(differ.getNewValue().toString()));
            }
        });

        return differences;
    }

    private void setName(JsonDifferenceDTO jsonDifferenceDTO) {
        BaseModuleLogService.translatorDifferInfo(jsonDifferenceDTO);
    }

    private String toEnableText(Object value) {
        return switch (String.valueOf(value)) {
        case "true" -> Translator.get("log.enable.true");
        case "false" -> Translator.get("log.enable.false");
        default -> null;
        };
    }

    protected void setDepartmentName(JsonDifferenceDTO differ) {
        if (differ.getOldValue() != null) {
            String userName = departmentService.getDepartmentName(differ.getOldValue().toString());
            differ.setOldValueName(userName);
        }
        if (differ.getNewValue() != null) {
            String userName = departmentService.getDepartmentName(differ.getNewValue().toString());
            differ.setNewValueName(userName);
        }
    }

    protected void setSupervisorName(JsonDifferenceDTO differ) {
        if (differ.getOldValue() != null) {
            String userName = organizationUserService.getSupervisorName(differ.getOldValue().toString());
            differ.setOldValueName(userName);
        }
        if (differ.getNewValue() != null) {
            String userName = organizationUserService.getSupervisorName(differ.getNewValue().toString());
            differ.setNewValueName(userName);
        }
    }
}
