package cn.cordys.crm.system.service;

import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.aspectj.constants.LogType;
import cn.cordys.common.dto.JsonDifferenceDTO;
import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.service.BaseResourceFieldService;
import cn.cordys.common.service.BaseService;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.common.util.JsonDifferenceUtils;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.approval.constants.ApprovalAction;
import cn.cordys.crm.system.domain.OperationLog;
import cn.cordys.crm.system.domain.OperationLogBlob;
import cn.cordys.crm.system.dto.request.OperationLogRequest;
import cn.cordys.crm.system.dto.response.OperationLogDetailResponse;
import cn.cordys.crm.system.dto.response.OperationLogResponse;
import cn.cordys.crm.system.mapper.ExtOperationLogMapper;
import cn.cordys.crm.system.mapper.ExtUserMapper;
import cn.cordys.mybatis.BaseMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.EnumUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 查询操作日志并按查看者的语言展示日志描述和字段差异。
 */
@Service
@Transactional(rollbackFor = Exception.class)
@Slf4j
public class SysOperationLogService {

    @Resource
    private ExtOperationLogMapper extOperationLogMapper;

    @Resource
    private ExtUserMapper extUserMapper;

    @Resource
    private BaseMapper<OperationLogBlob> operationLogBlobMapper;
    @Resource
    private BaseMapper<OperationLog> operationLogMapper;
    @Resource
    private BaseService baseService;

    /**
     * 操作日志列表查询
     */
    public List<OperationLogResponse> list(OperationLogRequest request, String orgId) {
        checkTime(request.getStartTime(), request.getEndTime());
        List<OperationLogResponse> list = extOperationLogMapper.list(request, orgId);
        handleData(list);
        return list;
    }

    /**
     * 处理数据
     *
     * @param list 操作日志列表
     */
    private void handleData(List<OperationLogResponse> list) {
        if (CollectionUtils.isNotEmpty(list)) {
            List<String> userIds = list.stream()
                    .map(OperationLogResponse::getOperator)
                    .collect(Collectors.toList());

            List<OptionDTO> userList = extUserMapper.selectUserOptionByIds(userIds);
            Map<String, String> userMap = userList.stream()
                    .collect(Collectors.toMap(OptionDTO::getIdAsString, OptionDTO::getName));

            list.forEach(item -> {
                item.setOperatorName(userMap.getOrDefault(item.getOperator(), StringUtils.EMPTY));
                item.setDetail(localizeDetail(item.getType(), item.getDetail()));
            });
        }
    }

    /**
     * 操作日志和资源变更记录共用。旧版曾直接保存中英文动作文案，无法识别的描述保留原文。
     */
    static String localizeDetail(String type, String detail) {
        if (!LogType.APPROVAL.equals(type) || StringUtils.isBlank(detail)) {
            return detail;
        }
        ApprovalAction action = switch (detail) {
        case "同意", "同意审批", "approve approval" -> ApprovalAction.APPROVE;
        case "驳回", "驳回审批", "reject approval" -> ApprovalAction.REJECT;
        case "加签", "加签审批", "sign approval" -> ApprovalAction.SIGN;
        case "退回", "退回审批", "back approval" -> ApprovalAction.BACK;
        case "撤回", "撤回审批", "revoke approval" -> ApprovalAction.REVOKE;
        default -> EnumUtils.getEnumIgnoreCase(ApprovalAction.class, detail);
        };
        if (action == null) {
            return detail;
        }
        String key = action == ApprovalAction.APPROVE ? "log.approvalStatus.APPROVED"
                : action.name().toLowerCase(Locale.ROOT);
        return Translator.get(key, detail);
    }

    /**
     * 时间校验
     *
     * @param startTime 开始时间
     * @param endTime   结束时间
     */
    private void checkTime(Long startTime, Long endTime) {
        if (startTime > endTime) {
            throw new GenericException(Translator.get("startTime_must_be_less_than_endTime"));
        }
    }

    /**
     * 获取日志详情
     *
     * @param id 日志ID
     * @return 日志详情
     */
    public OperationLogDetailResponse getLogDetail(String id, String orgId) {
        OperationLog operationLog = operationLogMapper.selectByPrimaryKey(id);
        if (operationLog == null || StringUtils.isBlank(orgId) || !orgId.equals(operationLog.getOrganizationId())) {
            throw new GenericException(Translator.get("log.not_found"));
        }

        // 构建基础响应对象
        OperationLogDetailResponse logResponse = BeanUtils.copyBean(new OperationLogDetailResponse(), operationLog);
        logResponse.setOperator(operationLog.getCreateUser());
        logResponse.setOperatorName(baseService.getUserName(logResponse.getOperator()));

        OperationLogBlob operationLogBlob = operationLogBlobMapper.selectByPrimaryKey(id);
        if (operationLogBlob == null) {
            return logResponse;
        }

        // 解析旧值和新值
        String oldString = Optional.ofNullable(operationLogBlob.getOriginalValue())
                .map(bytes -> new String(bytes, StandardCharsets.UTF_8))
                .orElse("");
        String newString = Optional.ofNullable(operationLogBlob.getModifiedValue())
                .map(bytes -> new String(bytes, StandardCharsets.UTF_8))
                .orElse("");

        try {
            List<JsonDifferenceDTO> differences = getJsonDifferences(oldString, newString);

            if (CollectionUtils.isNotEmpty(differences)) {
                // 获取模块对应处理服务
                BaseModuleLogService moduleLogService = ModuleLogServiceFactory
                        .getModuleLogService(operationLog.getModule());

                if (moduleLogService != null) {
                    moduleLogService.setOldValue(oldString);
                    moduleLogService.setNewValue(newString);
                    differences = moduleLogService.handleLogField(differences, orgId);
                } else {
                    handleDefaultDifferences(operationLog, differences);
                }
            }

            logResponse.setDiffs(differences);
        } catch (Exception e) {
            log.error("解析日志差异异常", e);
            throw new GenericException(Translator.get("data_parsing_exception"));
        }

        return logResponse;
    }

    public List<JsonDifferenceDTO> getJsonDifferences(String oldString, String newString) throws Exception {
        List<JsonDifferenceDTO> differences = new ArrayList<>();
        JsonDifferenceUtils.compareJson(oldString, newString, differences);

        // 过滤掉不需要的字段
        differences = filterIgnoreFields(differences);
        return differences;
    }

    // 默认差异处理逻辑
    private void handleDefaultDifferences(OperationLog operationLog, List<JsonDifferenceDTO> differences) {
        // 特殊处理合同业务更新字段
        if (Strings.CI.equals(operationLog.getModule(), LogModule.CONTRACT_BUSINESS_TITLE)
                && Strings.CI.equals(operationLog.getType(), LogType.UPDATE)) {
            differences.removeIf(diff -> Strings.CS.equalsAny(diff.getColumn(), "id", "type", "companyNumber",
                    "approvalStatus", "unapprovedReason"));
        }
        // 通用翻译
        differences.forEach(BaseModuleLogService::translatorDifferInfo);
    }

    /**
     * 过滤掉日志对比无需显示的字段
     * 例如：organizationId
     */
    private List<JsonDifferenceDTO> filterIgnoreFields(List<JsonDifferenceDTO> differences) {
        differences = differences
                .stream()
                .filter(differ -> !Strings.CS.equalsAny(differ.getColumn(),
                        "organizationId", "createUser", "updateUser", "createTime", "updateTime", "departmentName",
                        "supervisorName", "lastStage", "pos", "approved"))
                .filter(f -> !f.getColumn().contains(BaseResourceFieldService.REF_UNDERLINE))
                .collect(Collectors.toList());
        return differences;
    }
}
