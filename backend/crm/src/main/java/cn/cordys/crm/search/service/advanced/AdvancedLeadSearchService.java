package cn.cordys.crm.search.service.advanced;

import cn.cordys.common.constants.BusinessModuleField;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.ModuleKey;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.dto.FormOptionDTO;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.pager.PageUtils;
import cn.cordys.common.pager.PagerWithOption;
import cn.cordys.common.service.DataScopeService;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.common.utils.ConditionFilterUtils;
import cn.cordys.crm.lead.dto.request.LeadPageRequest;
import cn.cordys.crm.lead.dto.response.LeadListResponse;
import cn.cordys.crm.lead.mapper.ExtLeadMapper;
import cn.cordys.crm.lead.service.LeadListService;
import cn.cordys.crm.product.mapper.ExtProductMapper;
import cn.cordys.crm.search.response.advanced.AdvancedLeadResponse;
import cn.cordys.crm.search.service.BaseSearchService;
import cn.cordys.crm.system.constants.SystemResultCode;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.crm.system.service.ModuleFormService;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import jakarta.annotation.Resource;
import org.apache.commons.collections.CollectionUtils;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 线索高级搜索，按负责人数据权限控制结果中的敏感字段。
 */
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
    private DataScopeService dataScopeService;
    @Resource
    private LeadListService leadListService;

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

        Map<String, List<FormOptionDTO>> optionMap = buildLeadOptionMap(orgId, list, buildList);

        return PageUtils.setPageInfoWithOption(page, buildList, optionMap);
    }

    public Map<String, List<FormOptionDTO>> buildLeadOptionMap(String orgId, List<LeadListResponse> list,
            List<AdvancedLeadResponse> buildList) {
        // 处理自定义字段选项数据
        ModuleFormConfigDTO customerFormConfig = moduleFormCacheService.getBusinessFormConfig(FormKey.CLUE.getKey(),
                orgId);
        // 获取所有模块字段的值
        List<BaseModuleFieldValue> moduleFieldValues = moduleFormService.getBaseModuleFieldValues(list,
                LeadListResponse::getModuleFields);
        // 获取选项值对应的 option
        var optionMap = moduleFormService.getOptionMap(customerFormConfig, moduleFieldValues);

        // 补充负责人选项
        List<FormOptionDTO> ownerFieldOption = moduleFormService.getBusinessFieldOption(buildList,
                AdvancedLeadResponse::getOwner, AdvancedLeadResponse::getOwnerName);
        optionMap.put(BusinessModuleField.CLUE_OWNER.getBusinessKey(), ownerFieldOption);

        // 意向产品选项
        List<FormOptionDTO> productOption = FormOptionDTO.fromOptions(extProductMapper.getOptions(orgId));
        optionMap.put(BusinessModuleField.OPPORTUNITY_PRODUCTS.getBusinessKey(), productOption);
        return optionMap;
    }

    /**
     * 原列表保留字段供选项组装，复制到搜索结果后再清理无权读取的字段。
     */
    public List<AdvancedLeadResponse> buildLeadList(List<LeadListResponse> list, String orgId, String userId) {
        if (CollectionUtils.isEmpty(list)) {
            return new ArrayList<>();
        }
        var data = leadListService.load(list, orgId);

        List<AdvancedLeadResponse> returnList = new ArrayList<>();

        list.forEach(leadListResponse -> {
            leadListResponse.setModuleFields(data.fields().get(leadListResponse.getId()));
            leadListResponse.setRecyclePoolName(data.recyclePoolName(leadListResponse.getOwner()));
            leadListService.fillCommon(leadListResponse, data);
            leadListResponse.setReasonName(data.reasonNames().get(leadListResponse.getReasonId()));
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
