package cn.cordys.crm.lead.service;

import cn.cordys.aspectj.annotation.OperationLog;
import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.aspectj.constants.LogType;
import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.aspectj.dto.LogContextInfo;
import cn.cordys.common.constants.BusinessModuleField;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.dto.BasePageRequest;
import cn.cordys.common.dto.condition.CombineSearch;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.common.util.JSON;
import cn.cordys.common.util.Translator;
import cn.cordys.common.utils.RecycleConditionUtils;
import cn.cordys.crm.lead.domain.Lead;
import cn.cordys.crm.lead.domain.LeadPool;
import cn.cordys.crm.lead.domain.LeadPoolHiddenField;
import cn.cordys.crm.lead.domain.LeadPoolPickRule;
import cn.cordys.crm.lead.domain.LeadPoolRecycleRule;
import cn.cordys.crm.lead.dto.LeadPoolDTO;
import cn.cordys.crm.lead.dto.LeadPoolFieldConfigDTO;
import cn.cordys.crm.lead.dto.LeadPoolPickRuleDTO;
import cn.cordys.crm.lead.dto.LeadPoolRecycleRuleDTO;
import cn.cordys.crm.lead.dto.request.LeadPoolAddRequest;
import cn.cordys.crm.lead.dto.request.LeadPoolUpdateRequest;
import cn.cordys.crm.lead.mapper.ExtLeadPoolMapper;
import cn.cordys.crm.system.constants.RecycleConditionColumnKey;
import cn.cordys.crm.system.constants.RecycleConditionOperator;
import cn.cordys.crm.system.constants.RecycleConditionScopeKey;
import cn.cordys.crm.system.domain.User;
import cn.cordys.crm.system.dto.RuleConditionDTO;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.crm.system.service.UserExtendService;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import jakarta.annotation.Resource;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
@Transactional(rollbackFor = Exception.class)
public class LeadPoolService {

    @Resource
    private BaseMapper<Lead> leadMapper;
    @Resource
    private BaseMapper<User> userMapper;
    @Resource
    private BaseMapper<LeadPool> leadPoolMapper;
    @Resource
    private BaseMapper<LeadPoolHiddenField> leadPoolHiddenFieldMapper;
    @Resource
    private BaseMapper<LeadPoolPickRule> leadPoolPickRuleMapper;
    @Resource
    private BaseMapper<LeadPoolRecycleRule> leadPoolRecycleRuleMapper;
    @Resource
    private ExtLeadPoolMapper extLeadPoolMapper;
    @Resource
    private UserExtendService userExtendService;
    @Resource
    private ModuleFormCacheService moduleFormCacheService;

    /**
     * 分页获取线索池
     *
     * @param request 分页参数
     * @return 线索池列表
     */
    public List<LeadPoolDTO> page(BasePageRequest request, String organizationId) {
        List<LeadPoolDTO> pools = extLeadPoolMapper.list(request, organizationId);
        if (CollectionUtils.isEmpty(pools)) {
            return new ArrayList<>();
        }

        List<String> userIds = pools.stream().flatMap(pool -> Stream.of(pool.getCreateUser(), pool.getUpdateUser()))
                .toList();
        List<User> createOrUpdateUsers = userMapper.selectByIds(userIds.toArray(new String[0]));
        Map<String, String> userMap = createOrUpdateUsers.stream()
                .collect(Collectors.toMap(User::getId, User::getName));

        List<String> poolIds = pools.stream()
                .map(LeadPoolDTO::getId)
                .toList();

        LambdaQueryWrapper<LeadPoolPickRule> pickRuleWrapper = new LambdaQueryWrapper<>();
        pickRuleWrapper.in(LeadPoolPickRule::getPoolId, poolIds);

        List<LeadPoolPickRule> pickRules = leadPoolPickRuleMapper.selectListByLambda(pickRuleWrapper);
        Map<String, LeadPoolPickRule> pickRuleMap = pickRules.stream()
                .collect(Collectors.toMap(LeadPoolPickRule::getPoolId, pickRule -> pickRule));

        LambdaQueryWrapper<LeadPoolRecycleRule> recycleRuleWrapper = new LambdaQueryWrapper<>();
        recycleRuleWrapper.in(LeadPoolRecycleRule::getPoolId, poolIds);

        List<LeadPoolRecycleRule> recycleRules = leadPoolRecycleRuleMapper.selectListByLambda(recycleRuleWrapper);
        Map<String, LeadPoolRecycleRule> recycleRuleMap = recycleRules.stream()
                .collect(Collectors.toMap(LeadPoolRecycleRule::getPoolId, recycleRule -> recycleRule));

        Map<String, List<LeadPoolHiddenField>> hiddenFieldMap = getLeadPoolHiddenFieldsByPoolIds(poolIds)
                .stream()
                .collect(Collectors.groupingBy(LeadPoolHiddenField::getPoolId));

        List<BaseField> fields = moduleFormCacheService.getBusinessFormConfig(FormKey.CLUE.getKey(), organizationId)
                .getFields();

        pools.forEach(pool -> {
            pool.setMembers(userExtendService.getScope(JSON.parseArray(pool.getScopeId(), String.class)));
            pool.setOwners(userExtendService.getScope(JSON.parseArray(pool.getOwnerId(), String.class)));
            pool.setCreateUserName(userMap.get(pool.getCreateUser()));
            pool.setUpdateUserName(userMap.get(pool.getUpdateUser()));

            LeadPoolPickRuleDTO pickRule = new LeadPoolPickRuleDTO();
            BeanUtils.copyBean(pickRule, pickRuleMap.get(pool.getId()));
            LeadPoolRecycleRuleDTO recycleRule = new LeadPoolRecycleRuleDTO();
            LeadPoolRecycleRule leadPoolRecycleRule = recycleRuleMap.get(pool.getId());
            BeanUtils.copyBean(recycleRule, leadPoolRecycleRule);
            recycleRule.setConditions(JSON.parseArray(leadPoolRecycleRule.getCondition(), RuleConditionDTO.class));
            delOldTime(recycleRule);
            pool.setPickRule(pickRule);
            pool.setRecycleRule(recycleRule);

            Set<String> hiddenFieldIds;
            if (hiddenFieldMap.get(pool.getId()) != null) {
                hiddenFieldIds = hiddenFieldMap.get(pool.getId()).stream()
                        .map(LeadPoolHiddenField::getFieldId)
                        .collect(Collectors.toSet());
            } else {
                hiddenFieldIds = Set.of();
            }

            pool.setFieldConfigs(getLeadPoolFieldConfigs(fields, hiddenFieldIds));
        });

        return pools;
    }

    private void delOldTime(LeadPoolRecycleRuleDTO recycleRule) {
        recycleRule.getConditions().forEach(condition -> {
            if (Strings.CS.equals(condition.getColumn(), RecycleConditionColumnKey.STORAGE_TIME)
                    && Strings.CS.equals(condition.getOperator(), RecycleConditionOperator.DYNAMICS.name())) {
                String[] split = condition.getValue().split(",");
                if (StringUtils.isNotBlank(condition.getValue()) && split.length == 2) {
                    String dateValue = split[0];
                    String dateUnit = split[1];
                    dateUnit = switch (dateUnit) {
                    case "day" -> "BEFORE_DAY";
                    case "month" -> "BEFORE_MONTH";
                    case "week" -> "BEFORE_WEEK";
                    default -> dateUnit;
                    };
                    condition.setValue("CUSTOM," + dateValue + "," + dateUnit);
                }
            }
        });
    }

    public List<LeadPoolFieldConfigDTO> getLeadPoolFieldConfigs(List<BaseField> fields, Set<String> hiddenFieldIds) {
        return fields.stream().map(field -> {
            LeadPoolFieldConfigDTO hiddenFieldDTO = new LeadPoolFieldConfigDTO();
            hiddenFieldDTO.setFieldId(field.getId());
            hiddenFieldDTO.setFieldName(field.getName());
            hiddenFieldDTO.setEnable(!hiddenFieldIds.contains(field.getId()));
            hiddenFieldDTO
                    .setEditable(!Strings.CS.equals(field.getInternalKey(), BusinessModuleField.CLUE_NAME.getKey()));
            return hiddenFieldDTO;
        }).toList();
    }

    public List<LeadPoolHiddenField> getLeadPoolHiddenFieldsByPoolIds(List<String> poolIds) {
        LambdaQueryWrapper<LeadPoolHiddenField> hiddenFieldWrapper = new LambdaQueryWrapper<>();
        hiddenFieldWrapper.in(LeadPoolHiddenField::getPoolId, poolIds);
        return leadPoolHiddenFieldMapper.selectListByLambda(hiddenFieldWrapper);
    }

    /**
     * 添加线索池
     *
     * @param request 添加参数
     */
    @OperationLog(module = LogModule.SYSTEM_MODULE, type = LogType.ADD)
    public void add(LeadPoolAddRequest request, String currentUserId, String currentOrgId) {
        LeadPool pool = new LeadPool();
        BeanUtils.copyBean(pool, request);
        pool.setId(IDGenerator.nextStr());
        pool.setOrganizationId(currentOrgId);
        pool.setOwnerId(JSON.toJSONString(request.getOwnerIds()));
        pool.setScopeId(JSON.toJSONString(request.getScopeIds()));
        pool.setCreateTime(System.currentTimeMillis());
        pool.setCreateUser(currentUserId);
        pool.setUpdateTime(System.currentTimeMillis());
        pool.setUpdateUser(currentUserId);

        leadPoolMapper.insert(pool);

        LeadPoolPickRule pickRule = new LeadPoolPickRule();
        BeanUtils.copyBean(pickRule, request.getPickRule());
        pickRule.setId(IDGenerator.nextStr());
        pickRule.setPoolId(pool.getId());
        pickRule.setCreateTime(System.currentTimeMillis());
        pickRule.setCreateUser(currentUserId);
        pickRule.setUpdateTime(System.currentTimeMillis());
        pickRule.setUpdateUser(currentUserId);

        leadPoolPickRuleMapper.insert(pickRule);

        LeadPoolRecycleRule recycleRule = new LeadPoolRecycleRule();
        BeanUtils.copyBean(recycleRule, request.getRecycleRule());
        recycleRule.setId(IDGenerator.nextStr());
        recycleRule.setPoolId(pool.getId());
        recycleRule.setCreateTime(System.currentTimeMillis());
        recycleRule.setCreateUser(currentUserId);
        try {
            recycleRule.setCondition(JSON.toJSONString(request.getRecycleRule().getConditions()));
        } catch (Exception e) {
            throw new GenericException(Translator.get("customer_rule_condition_error"));
        }
        recycleRule.setUpdateTime(System.currentTimeMillis());
        recycleRule.setUpdateUser(currentUserId);

        leadPoolRecycleRuleMapper.insert(recycleRule);

        batchInsertLeadPoolHiddenFields(pool.getId(), request.getHiddenFieldIds());

        // 添加日志上下文
        OperationLogContext.setContext(LogContextInfo.builder()
                .modifiedValue(pool)
                .resourceId(pool.getId())
                .resourceName(Translator.get("module.clue.pool.setting"))
                .build());
    }

    /**
     * 修改线索池
     *
     * @param request 修改参数
     */
    @OperationLog(module = LogModule.SYSTEM_MODULE, type = LogType.UPDATE)
    public void update(LeadPoolUpdateRequest request, String currentUserId, String currentOrgId) {
        LeadPool originPool = checkPoolExist(request.getId());

        LeadPool pool = new LeadPool();
        BeanUtils.copyBean(pool, request);
        pool.setOrganizationId(currentOrgId);
        pool.setOwnerId(JSON.toJSONString(request.getOwnerIds()));
        pool.setScopeId(JSON.toJSONString(request.getScopeIds()));
        pool.setUpdateTime(System.currentTimeMillis());
        pool.setUpdateUser(currentUserId);

        leadPoolMapper.update(pool);

        LeadPoolPickRule pickRule = new LeadPoolPickRule();
        BeanUtils.copyBean(pickRule, request.getPickRule());
        pickRule.setPoolId(pool.getId());
        pickRule.setUpdateTime(System.currentTimeMillis());
        pickRule.setUpdateUser(currentUserId);

        extLeadPoolMapper.updatePickRule(pickRule);

        LeadPoolRecycleRule recycleRule = new LeadPoolRecycleRule();
        BeanUtils.copyBean(recycleRule, request.getRecycleRule());
        recycleRule.setPoolId(pool.getId());
        try {
            recycleRule.setCondition(JSON.toJSONString(request.getRecycleRule().getConditions()));
        } catch (Exception e) {
            throw new GenericException(Translator.get("customer_rule_condition_error"));
        }
        recycleRule.setUpdateTime(System.currentTimeMillis());
        recycleRule.setUpdateUser(currentUserId);

        extLeadPoolMapper.updateRecycleRule(recycleRule);

        if (request.getHiddenFieldIds() != null) {
            deleteLeadPoolHiddenFieldByPoolId(pool.getId());
            batchInsertLeadPoolHiddenFields(pool.getId(), request.getHiddenFieldIds());
        }

        OperationLogContext.setContext(
                LogContextInfo.builder()
                        .resourceId(pool.getId())
                        .resourceName(Translator.get("module.clue.pool.setting"))
                        .originalValue(originPool)
                        .modifiedValue(leadPoolMapper.selectByPrimaryKey(request.getId()))
                        .build());
    }

    private void batchInsertLeadPoolHiddenFields(String poolId, Set<String> fieldIds) {
        if (CollectionUtils.isEmpty(fieldIds)) {
            return;
        }
        List<LeadPoolHiddenField> leadPoolHiddenFields = fieldIds.stream()
                .map(fieldId -> {
                    LeadPoolHiddenField leadPoolHiddenField = new LeadPoolHiddenField();
                    leadPoolHiddenField.setFieldId(fieldId);
                    leadPoolHiddenField.setPoolId(poolId);
                    return leadPoolHiddenField;
                }).toList();
        leadPoolHiddenFieldMapper.batchInsert(leadPoolHiddenFields);
    }

    private void deleteLeadPoolHiddenFieldByPoolId(String poolId) {
        LeadPoolHiddenField leadPoolHiddenField = new LeadPoolHiddenField();
        leadPoolHiddenField.setPoolId(poolId);
        leadPoolHiddenFieldMapper.delete(leadPoolHiddenField);
    }

    /**
     * 线索池是否存在未领取线索
     *
     * @param id 线索池ID
     */
    public boolean checkNoPick(String id) {
        LambdaQueryWrapper<Lead> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Lead::getPoolId, id)
                .eq(Lead::getInSharedPool, true);
        return leadMapper.selectListByLambda(wrapper).stream()
                .anyMatch(lead -> StringUtils.isEmpty(lead.getTransitionId()));
    }

    /**
     * 删除线索池
     *
     * @param id 线索池ID
     */
    @OperationLog(module = LogModule.SYSTEM_MODULE, type = LogType.DELETE, resourceId = "{#id}")
    public void delete(String id) {
        checkPoolExist(id);
        leadPoolMapper.deleteByPrimaryKey(id);
        LeadPoolPickRule pickRule = new LeadPoolPickRule();
        pickRule.setPoolId(id);
        leadPoolPickRuleMapper.delete(pickRule);
        LeadPoolRecycleRule recycleRule = new LeadPoolRecycleRule();
        recycleRule.setPoolId(id);
        leadPoolRecycleRuleMapper.delete(recycleRule);
        deleteLeadPoolHiddenFieldByPoolId(id);

        // 设置操作对象
        OperationLogContext.setResourceName(Translator.get("module.clue.pool.setting"));
    }

    /**
     * 启用/禁用线索池
     *
     * @param id 线索池ID
     */
    @OperationLog(module = LogModule.SYSTEM_MODULE, type = LogType.UPDATE, resourceId = "{#id}")
    public void switchStatus(String id, String currentUserId) {
        LeadPool pool = checkPoolExist(id);

        Boolean oldEnable = pool.getEnable();
        Boolean newEnable = !BooleanUtils.isTrue(oldEnable);
        pool.setEnable(newEnable);
        pool.setUpdateTime(System.currentTimeMillis());
        pool.setUpdateUser(currentUserId);

        leadPoolMapper.updateById(pool);

        Map<String, String> originalVal = new HashMap<>(1);
        originalVal.put("module.switch", pool.getName() + ": " + Translator.get("log.enable." + oldEnable));
        Map<String, String> modifiedVal = new HashMap<>(1);
        modifiedVal.put("module.switch", pool.getName() + ": " + Translator.get("log.enable." + newEnable));

        OperationLogContext.setContext(
                LogContextInfo.builder()
                        .resourceName(Translator.get("module.clue.pool.setting"))
                        .originalValue(originalVal)
                        .modifiedValue(modifiedVal)
                        .build());
    }

    /**
     * 获取负责人默认线索池ID
     *
     * @param ownerIds       负责人ID集合
     * @param organizationId 组织ID
     * @return 默认线索池
     */
    public Map<String, LeadPool> getOwnersDefaultPoolMap(List<String> ownerIds, String organizationId) {
        Map<String, LeadPool> poolMap = new HashMap<>(4);
        List<LeadPool> pools = extLeadPoolMapper.getAllPool(organizationId);
        Map<String, List<String>> ownerScopeMap = userExtendService.getMultiScopeMap(ownerIds, organizationId);
        ownerIds.forEach(ownerId -> {
            List<LeadPool> matchPools = matchMultiScope(ownerScopeMap.get(ownerId), pools);
            if (CollectionUtils.isEmpty(matchPools)) {
                // not found pool for owner
                return;
            }
            poolMap.put(ownerId, matchPools.getFirst());
        });

        return poolMap;
    }

    /**
     * 匹配多个范围的线索池
     *
     * @param scopeIds 范围ID集合
     * @param pools    线索池列表
     * @return 命中范围的线索池列表
     */
    public List<LeadPool> matchMultiScope(List<String> scopeIds, List<LeadPool> pools) {
        /*
         * 命中线索池任意范围即返回(默认按照创建时间作为优先级)
         */
        if (CollectionUtils.isEmpty(scopeIds) || CollectionUtils.isEmpty(pools)) {
            return new ArrayList<>();
        }
        return pools.stream()
                .filter(pool -> {
                    List<String> poolScopes = JSON.parseArray(pool.getScopeId(), String.class);
                    return CollectionUtils.isNotEmpty(poolScopes) && CollectionUtils.containsAny(scopeIds, poolScopes);
                })
                .sorted(Comparator.comparing(LeadPool::getCreateTime).reversed())
                .collect(Collectors.toList());
    }

    /**
     * 计算剩余归属天数
     *
     * @param pool           线索池
     * @param collectionTime 领取时间
     * @param createTime     创建时间
     * @return 剩余归属天数
     */
    public Integer calcReservedDay(LeadPool pool, LeadPoolRecycleRule recycleRule, Long collectionTime,
            Long createTime) {
        if (pool == null || !pool.getAuto() || recycleRule == null) {
            return null;
        }

        // 判断线索池是否存在入库条件
        List<RuleConditionDTO> conditions = JSON.parseArray(recycleRule.getCondition(), RuleConditionDTO.class);
        return RecycleConditionUtils.calcRecycleDays(conditions, Math.min(collectionTime, createTime));
    }

    /**
     * 校验线索池是否存在
     *
     * @param id 线索池ID
     * @return 线索池
     */
    private LeadPool checkPoolExist(String id) {
        LeadPool pool = leadPoolMapper.selectByPrimaryKey(id);
        if (pool == null) {
            throw new GenericException(Translator.get("clue_pool_not_exist"));
        }
        return pool;
    }

    /**
     * 获取负责人最佳匹配公海
     *
     * @param pools 公海列表
     * @return 公海集合
     */
    public Map<List<String>, LeadPool> getOwnersBestMatchPoolMap(List<LeadPool> pools) {
        Map<List<String>, LeadPool> poolMap = new HashMap<>(4);
        pools.sort(Comparator.comparing(LeadPool::getCreateTime).reversed());
        for (LeadPool pool : pools) {
            List<String> exitOwnerIds = poolMap.keySet().stream().flatMap(List::stream).toList();
            List<String> scopeIds = JSON.parseArray(pool.getScopeId(), String.class);
            List<String> ownerIds = userExtendService.getScopeOwnerIds(scopeIds, pool.getOrganizationId());
            List<String> defaultOwnerIds = ownerIds.stream().distinct()
                    .filter(ownerId -> !exitOwnerIds.contains(ownerId)).toList();
            if (CollectionUtils.isEmpty(defaultOwnerIds)) {
                continue;
            }
            poolMap.put(defaultOwnerIds, pool);
        }
        return poolMap;
    }

    /**
     * 校验线索是否符合回收规则
     *
     * @param lead        线索
     * @param recycleRule 回收规则
     * @return 是否符合回收规则
     */
    public boolean checkRecycled(Lead lead, LeadPoolRecycleRule recycleRule) {
        boolean allMatch = Strings.CS.equals(CombineSearch.SearchMode.AND.name(), recycleRule.getOperator());
        List<RuleConditionDTO> conditions = JSON.parseArray(recycleRule.getCondition(), RuleConditionDTO.class);
        if (allMatch) {
            return conditions.stream().allMatch(condition -> matchTime(condition, lead));
        } else {
            return conditions.stream().anyMatch(condition -> matchTime(condition, lead));
        }
    }

    /**
     * 是否匹配时间规则
     *
     * @param condition 规则
     * @param lead      线索
     * @return 是否匹配
     */
    private boolean matchTime(RuleConditionDTO condition, Lead lead) {
        if (Strings.CS.equals(condition.getColumn(), RecycleConditionColumnKey.STORAGE_TIME)) {
            if (condition.getScope().contains(RecycleConditionScopeKey.CREATED)) {
                return RecycleConditionUtils.matchTime(condition, lead.getCreateTime());
            } else if (condition.getScope().contains(RecycleConditionScopeKey.PICKED)) {
                return RecycleConditionUtils.matchTime(condition, lead.getCollectionTime());
            } else {
                return RecycleConditionUtils.matchTime(condition, lead.getCreateTime())
                        || RecycleConditionUtils.matchTime(condition, lead.getCollectionTime());
            }
        } else {
            return RecycleConditionUtils.matchTime(condition, lead.getFollowTime());
        }
    }

    public void checkPermission(String id, String userId, String orgId) {
        LeadPool leadPool = checkPoolExist(id);
        List<String> ownerIds = userExtendService.getScopeOwnerIds(JSON.parseArray(leadPool.getOwnerId(), String.class),
                orgId);
        if (!ownerIds.contains(userId)) {
            throw new GenericException(Translator.get("no.operation.permission"));
        }
    }
}
