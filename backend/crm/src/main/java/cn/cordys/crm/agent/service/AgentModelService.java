package cn.cordys.crm.agent.service;

import cn.cordys.aspectj.annotation.OperationLog;
import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.aspectj.constants.LogType;
import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.aspectj.dto.LogContextInfo;
import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.pager.PageUtils;
import cn.cordys.common.pager.Pager;
import cn.cordys.common.service.BaseService;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.agent.constants.AgentModelScopeConstants;
import cn.cordys.crm.agent.domain.AgentModel;
import cn.cordys.crm.agent.dto.AgentModelDailyTotal;
import cn.cordys.crm.agent.dto.AgentModelDetailResponse;
import cn.cordys.crm.agent.dto.AgentModelOption;
import cn.cordys.crm.agent.dto.AgentModelPageRequest;
import cn.cordys.crm.agent.dto.AgentModelRequest;
import cn.cordys.crm.agent.dto.AgentModelResponse;
import cn.cordys.crm.agent.mapper.ExtAgentModelMapper;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import jakarta.annotation.Resource;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Transactional(rollbackFor = Exception.class)
public class AgentModelService extends BaseService {

    @Resource
    private BaseMapper<AgentModel> agentModelMapper;
    @Resource
    private ExtAgentModelMapper extAgentModelMapper;

    static BigDecimal normalizeDailyLimit(BigDecimal limit) {
        return limit != null && limit.signum() < 0 ? null : limit;
    }

    static boolean matchesScope(AgentModel model, String currentUser, String orgId, String scope) {
        return model != null && StringUtils.isNotBlank(orgId) && orgId.equals(model.getOrganizationId())
                && Strings.CS.equals(scope, model.getScope())
                && (AgentModelScopeConstants.SYSTEM.equals(scope)
                || (AgentModelScopeConstants.USER.equals(scope) && StringUtils.isNotBlank(currentUser)
                && currentUser.equals(model.getUserId())));
    }

    private static String scopeUserId(String scope, String currentUser) {
        return AgentModelScopeConstants.USER.equals(scope) ? currentUser : null;
    }

    /**
     * 把 apiKey 中间位用 * 掩码展示, 保留前4位,后2位; 过短则整段掩码。
     */
    static String maskApiKey(String apiKey) {
        if (StringUtils.isBlank(apiKey)) {
            return apiKey;
        }
        int length = apiKey.length();
        if (length <= 6) {
            return "****";
        }
        return apiKey.substring(0, 4) + "****" + apiKey.substring(length - 2);
    }

    public List<OptionDTO> listEnabledModels(String orgId) {
        return extAgentModelMapper.getEnableOptions(orgId);
    }

    public Pager<List<AgentModelResponse>> page(AgentModelPageRequest request, String currentUser, String orgId,
            String scope) {
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        List<AgentModelResponse> list = extAgentModelMapper.list(request, orgId, scopeUserId(scope, currentUser),
                scope);
        fillDailyTotal(list, orgId);
        list.forEach(model -> {
            model.setGlobalDailyLimit(normalizeDailyLimit(model.getGlobalDailyLimit()));
            model.setUserDailyLimit(normalizeDailyLimit(model.getUserDailyLimit()));
        });
        setCreateAndUpdateUserName(list);
        return PageUtils.setPageInfo(page, list);
    }

    /**
     * 回填当日（系统默认时区 0 点 ~ 次日 0 点）的模型使用总量。
     */
    private void fillDailyTotal(List<AgentModelResponse> list, String orgId) {
        if (CollectionUtils.isEmpty(list)) {
            return;
        }
        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = LocalDate.now(zone);
        long startTime = today.atStartOfDay(zone).toInstant().toEpochMilli();
        long endTime = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
        List<String> modelIds = list.stream().map(AgentModelResponse::getId).toList();
        Map<String, BigDecimal> totalMap = extAgentModelMapper.sumDailyTotalByModelIds(modelIds, orgId, startTime,
                        endTime)
                .stream()
                .collect(Collectors.toMap(AgentModelDailyTotal::getModelId, AgentModelDailyTotal::getDailyTotal,
                        (a, b) -> a));
        for (AgentModelResponse model : list) {
            model.setDailyTotal(totalMap.getOrDefault(model.getId(), BigDecimal.ZERO));
        }
    }

    public List<AgentModelOption> getChatOptions(String currentUser, String orgId) {
        return extAgentModelMapper.getChatOptions(orgId, currentUser);
    }

    public void saveLastSelectedModel(String modelId, String currentUser, String orgId) {
        extAgentModelMapper.saveLastSelectedModel(orgId, currentUser, modelId, System.currentTimeMillis());
    }

    public AgentModelDetailResponse getDetail(String id, String currentUser, String orgId, String scope) {
        AgentModel model = getModel(id, currentUser, orgId, scope);
        return new AgentModelDetailResponse(model.getId(), model.getDisplayName(), model.getModelName(),
                model.getProvider(), model.getApiUrl(), maskApiKey(model.getApiKey()), model.isEnable(),
                normalizeDailyLimit(model.getUserDailyLimit()), normalizeDailyLimit(model.getGlobalDailyLimit()),
                model.getModelParams(), model.getOrganizationId(), model.getScope(), model.getUserId(),
                model.getCreateUser(), model.getUpdateUser(), model.getCreateTime(), model.getUpdateTime());
    }

    @OperationLog(module = LogModule.AGENT_MODEL_CONFIG, type = LogType.ADD, operator = "{#currentUser}")
    public void add(AgentModelRequest request, String currentUser, String orgId, String scope) {
        // 同一组织、层级与用户内 displayName 唯一，避免选项展示歧义
        checkDisplayNameUnique(request.getDisplayName(), currentUser, orgId, scope, null);
        AgentModel model = BeanUtils.copyBean(new AgentModel(), request);
        model.setId(IDGenerator.nextStr());
        model.setEnable(Boolean.TRUE.equals(request.getEnable()));
        model.setOrganizationId(orgId);
        model.setScope(scope);
        model.setUserId(scopeUserId(scope, currentUser));
        model.setCreateUser(currentUser);
        model.setCreateTime(System.currentTimeMillis());
        model.setUpdateUser(currentUser);
        model.setUpdateTime(System.currentTimeMillis());
        agentModelMapper.insert(model);

        // 个人模型不设置资源上下文，日志切面会跳过记录。
        if (AgentModelScopeConstants.USER.equals(scope)) {
            return;
        }
        AgentModel logModel = logSafeCopy(model);
        OperationLogContext.setContext(LogContextInfo.builder()
                .resourceId(model.getId())
                .resourceName(model.getDisplayName())
                .modifiedValue(logModel)
                .build());
    }

    @OperationLog(module = LogModule.AGENT_MODEL_CONFIG, type = LogType.UPDATE, operator = "{#currentUser}")
    public void update(AgentModelRequest request, String currentUser, String orgId, String scope) {
        AgentModel model = getModel(request.getId(), currentUser, orgId, scope);
        AgentModel original = AgentModelScopeConstants.USER.equals(scope) ? null : logSafeCopy(model);
        // 取当前存储的真实 key, 用于判断编辑时是否仍为掩码占位值
        String storedApiKey = model.getApiKey();
        // 编辑时排除自身,其余记录的 displayName 仍须唯一
        checkDisplayNameUnique(request.getDisplayName(), currentUser, orgId, scope, request.getId());
        BeanUtils.copyBean(model, request);
        // 掩码表示未换密钥，利用选择性更新跳过该列，兼容超长历史值。
        boolean keepApiKey = Strings.CI.equals(request.getApiKey(), maskApiKey(storedApiKey));
        if (keepApiKey) {
            model.setApiKey(null);
        }
        model.setEnable(Boolean.TRUE.equals(request.getEnable()));
        model.setUpdateUser(currentUser);
        model.setUpdateTime(System.currentTimeMillis());
        agentModelMapper.updateById(model);
        // BaseMapper.updateById 会忽略 null 字段,每日限制需要显式更新以支持清空为 null
        extAgentModelMapper.updateDailyLimits(model);

        if (AgentModelScopeConstants.USER.equals(scope)) {
            return;
        }
        if (keepApiKey) {
            model.setApiKey(storedApiKey);
        }
        OperationLogContext.setContext(LogContextInfo.builder()
                .resourceId(model.getId())
                .resourceName(model.getDisplayName())
                .originalValue(original)
                .modifiedValue(logSafeCopy(model))
                .build());
    }

    @OperationLog(module = LogModule.AGENT_MODEL_CONFIG, type = LogType.DELETE, resourceId = "{#id}")
    public void delete(String id, String currentUser, String orgId, String scope) {
        AgentModel model = getModel(id, currentUser, orgId, scope);
        model.setApiKey(null);
        agentModelMapper.delete(model);
        if (!AgentModelScopeConstants.USER.equals(scope)) {
            OperationLogContext.setResourceName(model.getDisplayName());
        }
    }

    @OperationLog(module = LogModule.AGENT_MODEL_CONFIG, type = LogType.UPDATE, operator = "{#currentUser}")
    public void setEnabled(String id, boolean enable, String currentUser, String orgId, String scope) {
        AgentModel model = getModel(id, currentUser, orgId, scope);
        if (model.isEnable() == enable) {
            return;
        }
        if (extAgentModelMapper.updateEnabled(id, orgId, enable, currentUser, System.currentTimeMillis()) == 0) {
            return;
        }
        if (AgentModelScopeConstants.USER.equals(scope)) {
            return;
        }
        OperationLogContext.setContext(LogContextInfo.builder()
                .resourceId(model.getId())
                .resourceName(model.getDisplayName())
                .originalValue(Map.of("enable", !enable))
                .modifiedValue(Map.of("enable", enable))
                .build());
    }

    private AgentModel getModel(String id, String currentUser, String orgId, String scope) {
        AgentModel model = agentModelMapper.selectByPrimaryKey(id);
        if (!matchesScope(model, currentUser, orgId, scope)) {
            throw new GenericException(Translator.get("agent.model.not_exist"));
        }
        return model;
    }

    /**
     * 生成用于操作日志的对象副本, apiKey 一律掩码, 避免密钥明文落入日志。
     */
    private AgentModel logSafeCopy(AgentModel model) {
        AgentModel copy = BeanUtils.copyBean(new AgentModel(), model);
        copy.setApiKey(maskApiKey(copy.getApiKey()));
        return copy;
    }

    /**
     * 按组织、层级与用户校验 displayName 唯一。
     *
     * @param excludeId 编辑场景下传当前模型 id,新增场景传 null
     */
    private void checkDisplayNameUnique(String displayName, String currentUser, String orgId, String scope,
            String excludeId) {
        LambdaQueryWrapper<AgentModel> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(AgentModel::getDisplayName, displayName)
                .eq(AgentModel::getOrganizationId, orgId)
                .eq(AgentModel::getScope, scope)
                .eq(AgentModel::getUserId, scopeUserId(scope, currentUser));
        if (excludeId != null) {
            wrapper.nq(AgentModel::getId, excludeId);
        }
        List<AgentModel> duplicates = agentModelMapper.selectListByLambda(wrapper);
        if (CollectionUtils.isNotEmpty(duplicates)) {
            throw new GenericException(Translator.get("agent.model.name.duplicate"));
        }
    }
}
