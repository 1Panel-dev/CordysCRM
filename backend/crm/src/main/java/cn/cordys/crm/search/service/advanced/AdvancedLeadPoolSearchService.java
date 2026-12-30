package cn.cordys.crm.search.service.advanced;

import cn.cordys.common.constants.BusinessModuleField;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.InternalUser;
import cn.cordys.common.constants.ModuleKey;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.dto.BasePageRequest;
import cn.cordys.common.dto.FormOptionDTO;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.pager.PageUtils;
import cn.cordys.common.pager.PagerWithOption;
import cn.cordys.common.service.DataScopeService;
import cn.cordys.common.utils.ConditionFilterUtils;
import cn.cordys.crm.lead.dto.response.LeadListResponse;
import cn.cordys.crm.lead.mapper.ExtLeadMapper;
import cn.cordys.crm.lead.service.LeadListService;
import cn.cordys.crm.product.mapper.ExtProductMapper;
import cn.cordys.crm.search.response.advanced.AdvancedLeadPoolResponse;
import cn.cordys.crm.search.service.BaseSearchService;
import cn.cordys.crm.system.constants.FieldType;
import cn.cordys.crm.system.constants.SystemResultCode;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.crm.system.service.ModuleFormService;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import jakarta.annotation.Resource;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.collections.MapUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 线索池高级搜索，按可见线索池及数据权限控制结果中的敏感字段。
 */
@Service
public class AdvancedLeadPoolSearchService extends BaseSearchService<BasePageRequest, AdvancedLeadPoolResponse> {

    @Resource
    private ExtLeadMapper extLeadMapper;
    @Resource
    private LeadListService leadListService;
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
        Map<String, List<FormOptionDTO>> optionMap = buildOptionMap(orgId, list, buildList);
        return PageUtils.setPageInfoWithOption(page, buildList, optionMap);
    }

    /**
     * 按权限原地回填线索池结果，允许查看的数据仍需对电话字段脱敏。
     */
    public List<AdvancedLeadPoolResponse> buildListData(List<AdvancedLeadPoolResponse> list, String orgId,
            String userId) {
        if (CollectionUtils.isEmpty(list)) {
            return list;
        }
        var data = leadListService.load(list, orgId);

        //获取用户线索池
        Map<String, String> userPoolMap = getUserLeadPool(orgId, userId);
        ModuleFormConfigDTO moduleFormConfig = moduleFormCacheService.getBusinessFormConfig(FormKey.CLUE.getKey(),
                orgId);
        List<String> phoneTypeFieldIds = moduleFormConfig.getFields().stream()
                .filter(field -> Strings.CI.equals(field.getType(), FieldType.PHONE.name())).map(BaseField::getId)
                .toList();

        list.forEach(leadListResponse -> {
            boolean hasPermission = getHasPermission(userId, orgId, leadListResponse, userPoolMap);
            if (hasPermission) {
                leadListResponse.setModuleFields(data.fields().get(leadListResponse.getId()));
                leadListResponse.setRecyclePoolName(data.recyclePoolName(leadListResponse.getOwner()));
                leadListResponse.setReasonName(data.reasonNames().get(leadListResponse.getReasonId()));
            } else {
                leadListResponse.setModuleFields(new ArrayList<>());
                leadListResponse.setRecyclePoolName(null);
                leadListResponse.setReasonName(null);
                leadListResponse.setPhone(null);
                leadListResponse.setContact(null);
            }
            leadListService.fillCommon(leadListResponse, data);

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

    public Map<String, List<FormOptionDTO>> buildOptionMap(String orgId, List<AdvancedLeadPoolResponse> list,
            List<AdvancedLeadPoolResponse> buildList) {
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
                LeadListResponse::getOwner, LeadListResponse::getOwnerName);
        optionMap.put(BusinessModuleField.CLUE_OWNER.getBusinessKey(), ownerFieldOption);

        // 意向产品选项
        List<FormOptionDTO> productOption = FormOptionDTO.fromOptions(extProductMapper.getOptions(orgId));
        optionMap.put(BusinessModuleField.OPPORTUNITY_PRODUCTS.getBusinessKey(), productOption);
        return optionMap;
    }
}
