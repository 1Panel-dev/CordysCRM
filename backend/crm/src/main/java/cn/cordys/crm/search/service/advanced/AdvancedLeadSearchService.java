package cn.cordys.crm.search.service.advanced;

import cn.cordys.common.constants.BusinessModuleField;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.ModuleKey;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.dto.UserDeptDTO;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.pager.PageUtils;
import cn.cordys.common.pager.PagerWithOption;
import cn.cordys.common.service.BaseService;
import cn.cordys.common.service.DataScopeService;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.common.utils.ConditionFilterUtils;
import cn.cordys.crm.lead.domain.LeadPool;
import cn.cordys.crm.lead.domain.LeadPoolRecycleRule;
import cn.cordys.crm.lead.dto.request.LeadPageRequest;
import cn.cordys.crm.lead.dto.response.LeadListResponse;
import cn.cordys.crm.lead.mapper.ExtLeadMapper;
import cn.cordys.crm.lead.service.LeadFieldService;
import cn.cordys.crm.lead.service.LeadPoolService;
import cn.cordys.crm.product.mapper.ExtProductMapper;
import cn.cordys.crm.search.response.advanced.AdvancedLeadResponse;
import cn.cordys.crm.search.service.BaseSearchService;
import cn.cordys.crm.system.constants.DictModule;
import cn.cordys.crm.system.constants.SystemResultCode;
import cn.cordys.crm.system.domain.Dict;
import cn.cordys.crm.system.dto.DictConfigDTO;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.service.DictService;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.crm.system.service.ModuleFormService;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import jakarta.annotation.Resource;
import org.apache.commons.collections.CollectionUtils;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
public class AdvancedLeadSearchService extends BaseSearchService<LeadPageRequest, AdvancedLeadResponse> {

    @Resource
    private ExtLeadMapper extLeadMapper;
    @Resource
    private ExtProductMapper extProductMapper;
    @Resource
    private ModuleFormCacheService moduleFormCacheService;
    @Resource
    private ModuleFormService moduleFormService;
    @Resource
    private DictService dictService;
    @Resource
    private DataScopeService dataScopeService;
    @Resource
    private BaseService baseService;
    @Resource
    private LeadFieldService leadFieldService;
    @Resource
    private LeadPoolService leadPoolService;
    @Resource
    private BaseMapper<LeadPoolRecycleRule> recycleRuleMapper;

    @Override
    public PagerWithOption<List<AdvancedLeadResponse>> startSearch(LeadPageRequest request, String orgId,
            String userId) {
        // 查询当前组织下已启用的模块列表
        List<String> enabledModules = getEnabledModules();
        // 检查：如果客户模块未启用，抛出异常
        if (!enabledModules.contains(ModuleKey.CLUE.getKey())) {
            throw new GenericException(SystemResultCode.MODULE_ENABLE);
        }
        request.setPoolId(null);
        ConditionFilterUtils.parseCondition(request, FormKey.CLUE.getKey());
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        // 4. 查询并返回相似线索列表
        List<LeadListResponse> list = extLeadMapper.list(request, orgId, userId, null, false);
        if (CollectionUtils.isEmpty(list)) {
            return PageUtils.setPageInfoWithOption(page, List.of(), Map.of());
        }
        List<AdvancedLeadResponse> buildList = buildLeadList(list, orgId, userId);

        Map<String, List<OptionDTO>> optionMap = buildLeadOptionMap(orgId, list, buildList);

        return PageUtils.setPageInfoWithOption(page, buildList, optionMap);
    }

    public Map<String, List<OptionDTO>> buildLeadOptionMap(String orgId, List<LeadListResponse> list,
            List<AdvancedLeadResponse> buildList) {
        // 处理自定义字段选项数据
        ModuleFormConfigDTO customerFormConfig = moduleFormCacheService.getBusinessFormConfig(FormKey.CLUE.getKey(),
                orgId);
        // 获取所有模块字段的值
        List<BaseModuleFieldValue> moduleFieldValues = moduleFormService.getBaseModuleFieldValues(list,
                LeadListResponse::getModuleFields);
        // 获取选项值对应的 option
        Map<String, List<OptionDTO>> optionMap = moduleFormService.getOptionMap(customerFormConfig, moduleFieldValues);

        // 补充负责人选项
        List<OptionDTO> ownerFieldOption = moduleFormService.getBusinessFieldOption(buildList,
                AdvancedLeadResponse::getOwner, AdvancedLeadResponse::getOwnerName);
        optionMap.put(BusinessModuleField.CLUE_OWNER.getBusinessKey(), ownerFieldOption);

        // 意向产品选项
        List<OptionDTO> productOption = extProductMapper.getOptions(orgId);
        optionMap.put(BusinessModuleField.OPPORTUNITY_PRODUCTS.getBusinessKey(), productOption);
        return optionMap;
    }

    public List<AdvancedLeadResponse> buildLeadList(List<LeadListResponse> list, String orgId, String userId) {
        if (CollectionUtils.isEmpty(list)) {
            return new ArrayList<>();
        }
        List<String> leadIds = list.stream().map(LeadListResponse::getId)
                .collect(Collectors.toList());

        Map<String, List<BaseModuleFieldValue>> caseCustomFiledMap = leadFieldService.getResourceFieldMap(leadIds,
                true);

        List<String> ownerIds = list.stream()
                .map(LeadListResponse::getOwner)
                .distinct()
                .toList();

        List<String> followerIds = list.stream()
                .map(LeadListResponse::getFollower)
                .distinct()
                .toList();
        List<String> createUserIds = list.stream()
                .map(LeadListResponse::getCreateUser)
                .distinct()
                .toList();
        List<String> updateUserIds = list.stream()
                .map(LeadListResponse::getUpdateUser)
                .distinct()
                .toList();
        List<String> userIds = Stream.of(ownerIds, followerIds, createUserIds, updateUserIds)
                .flatMap(Collection::stream)
                .distinct()
                .toList();
        Map<String, String> userNameMap = baseService.getUserNameMap(userIds);

        // 获取负责人线索池信息
        Map<String, LeadPool> ownersDefaultPoolMap = leadPoolService.getOwnersDefaultPoolMap(ownerIds, orgId);
        List<String> poolIds = ownersDefaultPoolMap.values().stream().map(LeadPool::getId).distinct().toList();
        Map<String, LeadPoolRecycleRule> recycleRuleMap;
        if (CollectionUtils.isEmpty(poolIds)) {
            recycleRuleMap = Map.of();
        } else {
            LambdaQueryWrapper<LeadPoolRecycleRule> recycleRuleWrapper = new LambdaQueryWrapper<>();
            recycleRuleWrapper.in(LeadPoolRecycleRule::getPoolId, poolIds);
            List<LeadPoolRecycleRule> recycleRules = recycleRuleMapper.selectListByLambda(recycleRuleWrapper);
            recycleRuleMap = recycleRules.stream()
                    .collect(Collectors.toMap(LeadPoolRecycleRule::getPoolId, rule -> rule));
        }

        Map<String, UserDeptDTO> userDeptMap = baseService.getUserDeptMapByUserIds(ownerIds, orgId);

        // 线索池原因
        DictConfigDTO dictConf = dictService.getDictConf(DictModule.CLUE_POOL_RS.name(), orgId);
        List<Dict> dictList = dictConf.getDictList();
        Map<String, String> dictMap = dictList.stream().collect(Collectors.toMap(Dict::getId, Dict::getName));

        List<AdvancedLeadResponse> returnList = new ArrayList<>();

        list.forEach(leadListResponse -> {
            // 获取自定义字段
            List<BaseModuleFieldValue> leadFields = caseCustomFiledMap.get(leadListResponse.getId());
            leadListResponse.setModuleFields(leadFields);

            // 设置回收公海
            LeadPool reservePool = ownersDefaultPoolMap.get(leadListResponse.getOwner());
            leadListResponse.setRecyclePoolName(reservePool != null ? reservePool.getName() : null);
            // 计算剩余归属天数
            leadListResponse.setReservedDays(leadPoolService.calcReservedDay(reservePool,
                    reservePool != null ? recycleRuleMap.get(reservePool.getId()) : null,
                    leadListResponse.getCollectionTime(), leadListResponse.getCreateTime()));

            UserDeptDTO userDeptDTO = userDeptMap.get(leadListResponse.getOwner());
            if (userDeptDTO != null) {
                leadListResponse.setDepartmentId(userDeptDTO.getDeptId());
                leadListResponse.setDepartmentName(userDeptDTO.getDeptName());
            }
            leadListResponse.setFollowerName(userNameMap.get(leadListResponse.getFollower()));
            leadListResponse.setCreateUserName(userNameMap.get(leadListResponse.getCreateUser()));
            leadListResponse.setUpdateUserName(userNameMap.get(leadListResponse.getUpdateUser()));
            leadListResponse.setOwnerName(userNameMap.get(leadListResponse.getOwner()));
            leadListResponse.setReasonName(dictMap.get(leadListResponse.getReasonId()));
            AdvancedLeadResponse advancedLeadResponse = new AdvancedLeadResponse();
            BeanUtils.copyBean(advancedLeadResponse, leadListResponse);
            boolean hasPermission = dataScopeService.hasDataPermission(userId, orgId, leadListResponse.getOwner(),
                    PermissionConstants.LEAD_MANAGEMENT_READ);
            advancedLeadResponse.setHasPermission(hasPermission);
            if (!hasPermission) {
                advancedLeadResponse.setPhone(null);
                advancedLeadResponse.setContact(null);
                advancedLeadResponse.setModuleFields(new ArrayList<>());
                advancedLeadResponse.setReasonName(null);
                advancedLeadResponse.setRecyclePoolName(null);
            }
            returnList.add(advancedLeadResponse);
        });
        return returnList;
    }
}
