package cn.cordys.crm.lead.service;

import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.dto.UserDeptDTO;
import cn.cordys.common.service.BaseService;
import cn.cordys.crm.lead.domain.LeadPool;
import cn.cordys.crm.lead.domain.LeadPoolRecycleRule;
import cn.cordys.crm.lead.dto.response.LeadListResponse;
import cn.cordys.crm.system.constants.DictModule;
import cn.cordys.crm.system.domain.Dict;
import cn.cordys.crm.system.service.DictService;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 线索列表与高级搜索共用的批量查询和人员信息回填。每次调用仅加载当前页的数据。
 */
@Service
public class LeadListService {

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

    /**
     * 仅供当前页组装结果使用。字段、回收池名称及原因是否可见，由调用方按各自的权限规则决定。
     */
    public record ListData(Map<String, List<BaseModuleFieldValue>> fields, Map<String, String> userNames,
            Map<String, LeadPool> ownerPools, Map<String, LeadPoolRecycleRule> recycleRules,
            Map<String, UserDeptDTO> departments, Map<String, String> reasonNames) {

        public String recyclePoolName(String ownerId) {
            LeadPool pool = ownerPools.get(ownerId);
            return pool == null ? null : pool.getName();
        }
    }

    /**
     * 调用方先排除空页，再批量加载关联信息。用户 ID 按负责人、跟进人、创建人、更新人顺序去重。
     */
    public ListData load(List<? extends LeadListResponse> leads, String orgId) {
        List<String> leadIds = leads.stream().map(LeadListResponse::getId).collect(Collectors.toList());
        Map<String, List<BaseModuleFieldValue>> fields = leadFieldService.getResourceFieldMap(leadIds, true);
        List<String> ownerIds = leads.stream().map(LeadListResponse::getOwner).distinct().toList();
        List<String> userIds = Stream.of(
                        ownerIds.stream(),
                        leads.stream().map(LeadListResponse::getFollower),
                        leads.stream().map(LeadListResponse::getCreateUser),
                        leads.stream().map(LeadListResponse::getUpdateUser))
                .flatMap(Function.identity())
                .distinct()
                .toList();
        Map<String, String> userNames = baseService.getUserNameMap(userIds);
        Map<String, LeadPool> ownerPools = leadPoolService.getOwnersDefaultPoolMap(ownerIds, orgId);
        Map<String, LeadPoolRecycleRule> recycleRules = loadRecycleRules(ownerPools);
        Map<String, UserDeptDTO> departments = baseService.getUserDeptMapByUserIds(ownerIds, orgId);
        Map<String, String> reasonNames = dictService.getDictConf(DictModule.CLUE_POOL_RS.name(), orgId)
                .getDictList().stream().collect(Collectors.toMap(Dict::getId, Dict::getName));
        return new ListData(fields, userNames, ownerPools, recycleRules, departments, reasonNames);
    }

    private Map<String, LeadPoolRecycleRule> loadRecycleRules(Map<String, LeadPool> ownerPools) {
        List<String> poolIds = ownerPools.values().stream().map(LeadPool::getId).distinct().toList();
        if (poolIds.isEmpty()) {
            return Map.of();
        }
        LambdaQueryWrapper<LeadPoolRecycleRule> wrapper = new LambdaQueryWrapper<>();
        wrapper.in(LeadPoolRecycleRule::getPoolId, poolIds);
        return recycleRuleMapper.selectListByLambda(wrapper).stream()
                .collect(Collectors.toMap(LeadPoolRecycleRule::getPoolId, Function.identity()));
    }

    /**
     * 仅回填剩余归属天数、部门及人员名称，避免覆盖搜索结果已做的敏感字段清理。
     */
    public void fillCommon(LeadListResponse lead, ListData data) {
        LeadPool pool = data.ownerPools().get(lead.getOwner());
        LeadPoolRecycleRule rule = pool == null ? null : data.recycleRules().get(pool.getId());
        lead.setReservedDays(leadPoolService.calcReservedDay(pool, rule,
                lead.getCollectionTime(), lead.getCreateTime()));
        UserDeptDTO department = data.departments().get(lead.getOwner());
        if (department != null) {
            lead.setDepartmentId(department.getDeptId());
            lead.setDepartmentName(department.getDeptName());
        }
        lead.setFollowerName(data.userNames().get(lead.getFollower()));
        lead.setCreateUserName(data.userNames().get(lead.getCreateUser()));
        lead.setUpdateUserName(data.userNames().get(lead.getUpdateUser()));
        lead.setOwnerName(data.userNames().get(lead.getOwner()));
    }
}
