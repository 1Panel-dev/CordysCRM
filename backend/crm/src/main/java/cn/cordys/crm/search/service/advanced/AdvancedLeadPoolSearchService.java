package cn.cordys.crm.search.service.advanced;

import cn.cordys.common.constants.BusinessModuleField;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.InternalUser;
import cn.cordys.common.constants.ModuleKey;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.dto.BasePageRequest;
import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.dto.UserDeptDTO;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.pager.PageUtils;
import cn.cordys.common.pager.PagerWithOption;
import cn.cordys.common.service.BaseService;
import cn.cordys.common.service.DataScopeService;
import cn.cordys.common.utils.ConditionFilterUtils;
import cn.cordys.crm.lead.domain.LeadPool;
import cn.cordys.crm.lead.domain.LeadPoolRecycleRule;
import cn.cordys.crm.lead.dto.response.LeadListResponse;
import cn.cordys.crm.lead.mapper.ExtLeadMapper;
import cn.cordys.crm.lead.service.LeadFieldService;
import cn.cordys.crm.lead.service.LeadPoolService;
import cn.cordys.crm.product.mapper.ExtProductMapper;
import cn.cordys.crm.search.response.advanced.AdvancedLeadPoolResponse;
import cn.cordys.crm.search.service.BaseSearchService;
import cn.cordys.crm.system.constants.DictModule;
import cn.cordys.crm.system.constants.FieldType;
import cn.cordys.crm.system.constants.SystemResultCode;
import cn.cordys.crm.system.domain.Dict;
import cn.cordys.crm.system.dto.DictConfigDTO;
import cn.cordys.crm.system.dto.field.base.BaseField;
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
import org.apache.commons.collections.MapUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
public class AdvancedLeadPoolSearchService extends BaseSearchService<BasePageRequest, AdvancedLeadPoolResponse> {

    @Resource
    private ExtLeadMapper extLeadMapper;
    @Resource
    private LeadFieldService leadFieldService;
    @Resource
    private BaseService baseService;
    @Resource
    private LeadPoolService leadPoolService;
    @Resource
    private BaseMapper<LeadPoolRecycleRule> recycleRuleMapper;
    @Resource
    private DictService dictService;
    @Resource
    private ModuleFormCacheService moduleFormCacheService;
    @Resource
    private ModuleFormService moduleFormService;
    @Resource
    private ExtProductMapper extProductMapper;
    @Resource
    private DataScopeService dataScopeService;

    @Override
    public PagerWithOption<List<AdvancedLeadPoolResponse>> startSearch(BasePageRequest request, String orgId,
            String userId) {
        // 查询当前组织下已启用的模块列表
        List<String> enabledModules = getEnabledModules();

        // 检查：如果线索模块未启用，抛出异常
        if (!enabledModules.contains(ModuleKey.CLUE.getKey())) {
            throw new GenericException(SystemResultCode.MODULE_ENABLE);
        }
        ConditionFilterUtils.parseCondition(request, FormKey.CLUE.getKey());
        // 查询重复线索池线索列表
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        List<AdvancedLeadPoolResponse> list = extLeadMapper.leadPoolList(request, orgId);
        if (CollectionUtils.isEmpty(list)) {
            return PageUtils.setPageInfoWithOption(page, List.of(), Map.of());
        }
        List<AdvancedLeadPoolResponse> buildList = buildListData(list, orgId, userId);
        Map<String, List<OptionDTO>> optionMap = buildOptionMap(orgId, list, buildList);
        return PageUtils.setPageInfoWithOption(page, buildList, optionMap);
    }

    public List<AdvancedLeadPoolResponse> buildListData(List<AdvancedLeadPoolResponse> list, String orgId,
            String userId) {
        if (CollectionUtils.isEmpty(list)) {
            return list;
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

        //获取用户线索池
        Map<String, String> userPoolMap = getUserLeadPool(orgId, userId);
        ModuleFormConfigDTO moduleFormConfig = moduleFormCacheService.getBusinessFormConfig(FormKey.CLUE.getKey(),
                orgId);
        List<String> phoneTypeFieldIds = moduleFormConfig.getFields().stream()
                .filter(field -> Strings.CI.equals(field.getType(), FieldType.PHONE.name())).map(BaseField::getId)
                .toList();

        list.forEach(leadListResponse -> {
            boolean hasPermission = getHasPermission(userId, orgId, leadListResponse, userPoolMap);
            // 设置回收公海
            LeadPool reservePool = ownersDefaultPoolMap.get(leadListResponse.getOwner());
            // 获取自定义字段
            if (hasPermission) {
                List<BaseModuleFieldValue> leadFields = caseCustomFiledMap.get(leadListResponse.getId());
                leadListResponse.setModuleFields(leadFields);
                leadListResponse.setRecyclePoolName(reservePool != null ? reservePool.getName() : null);
                leadListResponse.setReasonName(dictMap.get(leadListResponse.getReasonId()));
            } else {
                leadListResponse.setModuleFields(new ArrayList<>());
                leadListResponse.setRecyclePoolName(null);
                leadListResponse.setReasonName(null);
                leadListResponse.setPhone(null);
                leadListResponse.setContact(null);
            }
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

            leadListResponse.setHasPermission(hasPermission);
            leadListResponse.setPoolName(userPoolMap.get(leadListResponse.getPoolId()));

            if (StringUtils.isNotBlank(leadListResponse.getPhone())) {
                leadListResponse.setPhone(
                        (String) getPhoneFieldValue(leadListResponse.getPhone(), leadListResponse.getPhone().length()));
            }
            if (CollectionUtils.isNotEmpty(leadListResponse.getModuleFields())) {
                leadListResponse.getModuleFields().stream().forEach(moduleField -> {
                    if (phoneTypeFieldIds.contains(moduleField.getFieldId())
                            && StringUtils.isNotBlank(moduleField.getFieldValue().toString())) {
                        moduleField.setFieldValue((getPhoneFieldValue(moduleField.getFieldValue(),
                                moduleField.getFieldValue().toString().length())));
                    }
                });
            }
        });

        return list;
    }

    private boolean getHasPermission(String userId, String orgId, AdvancedLeadPoolResponse leadListResponse,
            Map<String, String> userPoolMap) {
        if (Strings.CI.equals(userId, InternalUser.ADMIN.getValue())) {
            return true;
        }
        if (MapUtils.isEmpty(userPoolMap)) {
            return false;
        }
        boolean hasPool = userPoolMap.containsKey(leadListResponse.getPoolId());
        boolean hasPermission = dataScopeService.hasDataPermission(userId, orgId, new ArrayList<>(),
                PermissionConstants.LEAD_MANAGEMENT_POOL_READ);

        return hasPool && hasPermission;
    }

    public Map<String, List<OptionDTO>> buildOptionMap(String orgId, List<AdvancedLeadPoolResponse> list,
            List<AdvancedLeadPoolResponse> buildList) {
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
                LeadListResponse::getOwner, LeadListResponse::getOwnerName);
        optionMap.put(BusinessModuleField.CLUE_OWNER.getBusinessKey(), ownerFieldOption);

        // 意向产品选项
        List<OptionDTO> productOption = extProductMapper.getOptions(orgId);
        optionMap.put(BusinessModuleField.OPPORTUNITY_PRODUCTS.getBusinessKey(), productOption);
        return optionMap;
    }
}
