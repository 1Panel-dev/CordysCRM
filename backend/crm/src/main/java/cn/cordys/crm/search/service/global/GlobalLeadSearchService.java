package cn.cordys.crm.search.service.global;

import cn.cordys.common.constants.BusinessModuleField;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.ModuleKey;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.dto.BasePageRequest;
import cn.cordys.common.dto.UserDeptDTO;
import cn.cordys.common.dto.condition.FilterCondition;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.pager.PageUtils;
import cn.cordys.common.pager.Pager;
import cn.cordys.common.service.BaseService;
import cn.cordys.common.service.DataScopeService;
import cn.cordys.common.utils.ConditionFilterUtils;
import cn.cordys.crm.lead.domain.Lead;
import cn.cordys.crm.lead.mapper.ExtLeadMapper;
import cn.cordys.crm.lead.service.LeadFieldService;
import cn.cordys.crm.search.constants.SearchModuleEnum;
import cn.cordys.crm.search.constants.SearchPhoneEnum;
import cn.cordys.crm.search.domain.SearchFieldMaskConfig;
import cn.cordys.crm.search.domain.UserSearchConfig;
import cn.cordys.crm.search.response.global.GlobalLeadResponse;
import cn.cordys.crm.search.service.BaseSearchService;
import cn.cordys.crm.system.constants.FieldType;
import cn.cordys.crm.system.constants.SystemResultCode;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.service.ModuleFormCacheService;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class GlobalLeadSearchService extends BaseSearchService<BasePageRequest, GlobalLeadResponse> {

    @Resource
    private ExtLeadMapper extLeadMapper;
    @Resource
    private BaseMapper<Lead> leadMapper;
    @Resource
    private BaseService baseService;
    @Resource
    private LeadFieldService leadFieldService;
    @Resource
    private DataScopeService dataScopeService;
    @Resource
    private ModuleFormCacheService moduleFormCacheService;

    @Override
    public Pager<List<GlobalLeadResponse>> startSearchNoOption(BasePageRequest request, String orgId, String userId) {
        //获取查询关键字
        String keyword = request.getKeyword();
        if (StringUtils.isBlank(keyword)) {
            Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
            return PageUtils.setPageInfo(page, List.of());
        }
        // 查询当前组织下已启用的模块列表
        List<String> enabledModules = getEnabledModules();
        // 检查：如果有商机读取权限但商机模块未启用，抛出异常
        if (!enabledModules.contains(ModuleKey.CLUE.getKey())) {
            throw new GenericException(SystemResultCode.MODULE_ENABLE);
        }
        //查询当前用户搜索配置
        List<UserSearchConfig> userSearchConfigs = getUserSearchConfigs(userId, orgId, FormKey.CLUE.getKey(),
                SearchModuleEnum.SEARCH_ADVANCED_LEAD);
        //记住当前一共有多少字段，避免固定展示列与自由选择列字段重复
        Set<String> fieldIdSet = new HashSet<>();
        //记住选择的内置列,除自定义字段外，用户还会选择一些内置字段
        Map<String, String> internalKeyMap = new HashMap<>();
        List<FilterCondition> conditions = new ArrayList<>();
        //用户配置设置:
        // 1.用户没配置过，设置默认查询条件;
        // 2.用户有配置，使用用户配置的查询条件;
        // 3.用户当前模块没配置，直接返回;
        if (CollectionUtils.isNotEmpty(userSearchConfigs)) {
            List<UserSearchConfig> leadSearchConfigs = userSearchConfigs.stream()
                    .filter(t -> Strings.CI.equals(t.getModuleType(), SearchModuleEnum.SEARCH_ADVANCED_LEAD)).toList();
            if (CollectionUtils.isEmpty(leadSearchConfigs)) {
                Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
                return PageUtils.setPageInfo(page, List.of());
            }
            for (UserSearchConfig userSearchConfig : leadSearchConfigs) {
                //如果和固定展示列名重复不加入fieldIdSet
                if (StringUtils.isBlank(userSearchConfig.getBusinessKey())) {
                    fieldIdSet.add(userSearchConfig.getFieldId());
                } else if (!Strings.CI.equals(userSearchConfig.getBusinessKey(),
                        BusinessModuleField.CLUE_NAME.getBusinessKey()) &&
                        !Strings.CI.equals(userSearchConfig.getBusinessKey(),
                                BusinessModuleField.CLUE_OWNER.getBusinessKey())
                        &&
                        !Strings.CI.equals(userSearchConfig.getBusinessKey(),
                                BusinessModuleField.CLUE_PRODUCTS.getBusinessKey())
                        &&
                        !Strings.CI.equals(userSearchConfig.getBusinessKey(),
                                BusinessModuleField.CLUE_CONTACT_PHONE.getBusinessKey())) {
                    fieldIdSet.add(userSearchConfig.getFieldId());
                }
                if (StringUtils.isNotBlank(userSearchConfig.getBusinessKey())
                        && !Strings.CI.equals(userSearchConfig.getBusinessKey(),
                                BusinessModuleField.CLUE_NAME.getBusinessKey())
                        &&
                        !Strings.CI.equals(userSearchConfig.getBusinessKey(),
                                BusinessModuleField.CLUE_OWNER.getBusinessKey())
                        &&
                        !Strings.CI.equals(userSearchConfig.getBusinessKey(),
                                BusinessModuleField.CLUE_PRODUCTS.getBusinessKey())
                        &&
                        !Strings.CI.equals(userSearchConfig.getBusinessKey(),
                                BusinessModuleField.CLUE_CONTACT_PHONE.getBusinessKey())) {
                    internalKeyMap.put(userSearchConfig.getFieldId(), userSearchConfig.getBusinessKey());
                }

                buildOtherFilterCondition(orgId, userSearchConfig, keyword, conditions);
            }
        } else {
            //设置默认查询属性
            FilterCondition nameCondition = getFilterCondition("name", keyword,
                    FilterCondition.CombineConditionOperator.CONTAINS.toString(), FieldType.INPUT.toString());
            conditions.add(nameCondition);
            StringUtils.deleteWhitespace(keyword);
            List<String> phoneList = new ArrayList<>();
            phoneList.add(keyword);
            for (String value : SearchPhoneEnum.VALUES) {
                phoneList.add(value + keyword);
            }
            FilterCondition phoneCondition = getFilterCondition("phone", phoneList,
                    FilterCondition.CombineConditionOperator.IN.toString(), FieldType.DATA_SOURCE.toString());
            conditions.add(phoneCondition);
        }
        if (CollectionUtils.isEmpty(conditions)) {
            Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
            return PageUtils.setPageInfo(page, List.of());
        }
        //构造查询参数
        buildCombineSearch(conditions, request);
        ConditionFilterUtils.parseCondition(request, FormKey.CLUE.getKey());
        // 查询重复商机列表
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        List<GlobalLeadResponse> globalLeadResponses = extLeadMapper.globalSearchList(request, orgId);
        if (CollectionUtils.isEmpty(globalLeadResponses)) {
            return PageUtils.setPageInfo(page, List.of());
        }
        //获取系统设置的脱敏字段
        List<SearchFieldMaskConfig> searchFieldMaskConfigs = getSearchFieldMaskConfigs(orgId,
                SearchModuleEnum.SEARCH_ADVANCED_LEAD);
        List<GlobalLeadResponse> buildList = buildListData(globalLeadResponses, orgId, userId, searchFieldMaskConfigs,
                fieldIdSet, internalKeyMap);
        return PageUtils.setPageInfo(page, buildList);
    }

    public List<GlobalLeadResponse> buildListData(List<GlobalLeadResponse> list, String orgId, String userId,
            List<SearchFieldMaskConfig> searchFieldMaskConfigs, Set<String> fieldIdSet,
            Map<String, String> internalKeyMap) {
        List<String> leadIds = list.stream().map(GlobalLeadResponse::getId)
                .collect(Collectors.toList());
        Map<String, List<BaseModuleFieldValue>> leadFiledMap = leadFieldService.getResourceFieldMap(leadIds, true);

        List<String> ownerIds = list.stream()
                .map(GlobalLeadResponse::getOwner)
                .distinct()
                .toList();

        Map<String, String> userNameMap = baseService.getUserNameMap(ownerIds);

        Map<String, String> productNameMap = getProductNameMap(orgId);

        Map<String, UserDeptDTO> userDeptMap = baseService.getUserDeptMapByUserIds(ownerIds, orgId);
        //处理内置字段的选项
        List<Lead> leads = new ArrayList<>();
        if (MapUtils.isNotEmpty(internalKeyMap)) {
            leads = leadMapper.selectListByLambda(new LambdaQueryWrapper<Lead>()
                    .in(Lead::getId, leadIds)
                    .eq(Lead::getOrganizationId, orgId));
        }
        Map<String, Lead> internalKeyValueMap = leads.stream().collect(Collectors.toMap(Lead::getId, t -> t));
        // 处理自定义字段选项数据
        ModuleFormConfigDTO leadFormConfig = moduleFormCacheService.getBusinessFormConfig(FormKey.CLUE.getKey(), orgId);
        Map<String, SearchFieldMaskConfig> searchFieldMaskConfigMap = searchFieldMaskConfigs.stream()
                .collect(Collectors.toMap(SearchFieldMaskConfig::getFieldId, t -> t));
        list.forEach(globalLeadResponse -> {
            // 判断该数据是否有权限
            boolean hasPermission = dataScopeService.hasDataPermission(userId, orgId, globalLeadResponse.getOwner(),
                    PermissionConstants.LEAD_MANAGEMENT_READ);
            // 处理自定义字段数据
            if (CollectionUtils.isNotEmpty(fieldIdSet)) {
                List<BaseModuleFieldValue> returnOpportunityFields = getBaseModuleFieldValues(fieldIdSet,
                        globalLeadResponse.getId(), leadFiledMap, leadFormConfig, searchFieldMaskConfigMap,
                        hasPermission);

                globalLeadResponse.setModuleFields(returnOpportunityFields);
            }
            //处理内置字段
            Lead lead = internalKeyValueMap.get(globalLeadResponse.getId());
            List<BaseModuleFieldValue> baseModuleFieldValues = buildInternalField(internalKeyMap,
                    searchFieldMaskConfigMap, hasPermission, lead, Lead.class);
            List<BaseModuleFieldValue> moduleFields = globalLeadResponse.getModuleFields();
            if (CollectionUtils.isEmpty(moduleFields)) {
                globalLeadResponse.setModuleFields(baseModuleFieldValues);
            } else {
                moduleFields.addAll(baseModuleFieldValues);
                globalLeadResponse.setModuleFields(moduleFields);
            }
            globalLeadResponse.setOwnerName(userNameMap.get(globalLeadResponse.getOwner()));

            UserDeptDTO userDeptDTO = userDeptMap.get(globalLeadResponse.getOwner());
            if (userDeptDTO != null) {
                globalLeadResponse.setDepartmentName(userDeptDTO.getDeptName());
            }
            //固定展示列脱敏设置
            List<String> productNames = getProductNames(globalLeadResponse.getProducts(), productNameMap);
            globalLeadResponse.setProducts(productNames);
            if (!hasPermission) {
                searchFieldMaskConfigMap.forEach((fieldId, searchFieldMaskConfig) -> {
                    if (Strings.CI.equals(searchFieldMaskConfig.getBusinessKey(), "name")) {
                        globalLeadResponse.setName((String) getInputFieldValue(globalLeadResponse.getName(),
                                globalLeadResponse.getName().length()));
                    }
                    if (Strings.CI.equals(searchFieldMaskConfig.getBusinessKey(), "products")) {
                        List<String> maskProductNames = productNames.stream()
                                .map(t -> (String) getInputFieldValue(t, t.length())).toList();
                        globalLeadResponse.setProducts(maskProductNames);
                    }
                    if (Strings.CI.equals(searchFieldMaskConfig.getBusinessKey(), "phone")
                            && StringUtils.isNotBlank(globalLeadResponse.getPhone())) {
                        globalLeadResponse.setPhone((String) getPhoneFieldValue(globalLeadResponse.getPhone(),
                                globalLeadResponse.getPhone().length()));
                    }
                });
            }
            globalLeadResponse.setHasPermission(hasPermission);
        });
        return list;
    }

}
