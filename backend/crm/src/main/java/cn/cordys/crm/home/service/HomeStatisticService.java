package cn.cordys.crm.home.service;

import cn.cordys.common.constants.BusinessSearchType;
import cn.cordys.common.constants.InternalUser;
import cn.cordys.common.constants.RoleDataScope;
import cn.cordys.common.dto.BaseTreeNode;
import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.dto.RoleDataScopeDTO;
import cn.cordys.common.dto.RolePermissionDTO;
import cn.cordys.common.permission.PermissionCache;
import cn.cordys.common.service.DataScopeService;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.common.util.JSON;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.home.constants.HomeStatisticPeriod;
import cn.cordys.crm.home.dto.request.HomeOppStatisticSearchWrapperRequest;
import cn.cordys.crm.home.dto.request.HomeStatisticBaseSearchRequest;
import cn.cordys.crm.home.dto.request.HomeStatisticSearchRequest;
import cn.cordys.crm.home.dto.request.HomeStatisticSearchWrapperRequest;
import cn.cordys.crm.home.dto.response.HomeLeadStatistic;
import cn.cordys.crm.home.dto.response.HomeOpportunityStatistic;
import cn.cordys.crm.home.dto.response.HomeStatisticSearchResponse;
import cn.cordys.crm.lead.mapper.ExtLeadMapper;
import cn.cordys.crm.opportunity.constants.OpportunityStageScenario;
import cn.cordys.crm.opportunity.mapper.ExtOpportunityMapper;
import cn.cordys.crm.system.domain.OrganizationUser;
import cn.cordys.crm.system.service.DepartmentService;
import cn.cordys.crm.system.service.RoleService;
import cn.cordys.security.SessionUtils;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 按调用方已核定的数据权限和统计周期汇总首页线索与商机。
 */
@Service
@Transactional(rollbackFor = Exception.class)
@Slf4j
public class HomeStatisticService {

    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    @Resource
    private ExtLeadMapper extLeadMapper;
    @Resource
    private ExtOpportunityMapper extOpportunityMapper;
    @Resource
    private DataScopeService dataScopeService;
    @Resource
    private PermissionCache permissionCache;
    @Resource
    private DepartmentService departmentService;
    @Resource
    private RoleService roleService;

    public HomeLeadStatistic getLeadStatistic(HomeStatisticBaseSearchRequest request,
            DeptDataPermissionDTO deptDataPermission, String orgId, String userId) {
        HomeLeadStatistic leadStatistic = new HomeLeadStatistic();
        try {
            for (HomeStatisticPeriod statisticPeriod : HomeStatisticPeriod.values()) {
                HomeStatisticSearchRequest searchRequest = BeanUtils.copyBean(new HomeStatisticSearchRequest(),
                        request);
                searchRequest.setPeriod(statisticPeriod.name());
                HomeStatisticSearchWrapperRequest wrapperRequest = new HomeStatisticSearchWrapperRequest(searchRequest,
                        deptDataPermission, orgId, userId);

                // 多线程执行
                Future<HomeStatisticSearchResponse<Long>> getNewLeadStatistic = executor
                        .submit(() -> getStatisticSearchResponse(wrapperRequest, this::getNewLeadCount));

                switch (statisticPeriod) {
                case TODAY -> leadStatistic.setTodayClue(getNewLeadStatistic.get());
                case THIS_WEEK -> leadStatistic.setThisWeekClue(getNewLeadStatistic.get());
                case THIS_MONTH -> leadStatistic.setThisMonthClue(getNewLeadStatistic.get());
                case THIS_YEAR -> leadStatistic.setThisYearClue(getNewLeadStatistic.get());
                }
            }
        } catch (Exception e) {
            log.error(e.getMessage(), e);
        }
        return leadStatistic;
    }

    public HomeOpportunityStatistic getOpportunityStatistic(HomeStatisticBaseSearchRequest request,
            OpportunityStageScenario opportunityStageScenario,
            DeptDataPermissionDTO deptDataPermission,
            String orgId, String userId) {
        HomeOpportunityStatistic opportunityStatistic = new HomeOpportunityStatistic();
        for (HomeStatisticPeriod statisticPeriod : HomeStatisticPeriod.values()) {
            HomeStatisticSearchRequest searchRequest = BeanUtils.copyBean(new HomeStatisticSearchRequest(), request);
            searchRequest.setPeriod(statisticPeriod.name());
            HomeOppStatisticSearchWrapperRequest wrapperRequest = new HomeOppStatisticSearchWrapperRequest(
                    searchRequest, deptDataPermission, orgId, userId);
            if (opportunityStageScenario != null) {
                wrapperRequest.setStageScenario(opportunityStageScenario.name());
            }

            // 多线程执行
            Future<HomeStatisticSearchResponse<Long>> getNewOpportunityStatistic = executor
                    .submit(() -> getStatisticSearchResponse(wrapperRequest, this::getOpportunityCount));
            Future<HomeStatisticSearchResponse<BigDecimal>> getNewOpportunityTotalAmount = executor
                    .submit(() -> getStatisticSearchResponse(wrapperRequest, this::getOpportunityAmount));
            try {
                switch (statisticPeriod) {
                case TODAY -> {
                    opportunityStatistic.setTodayOpportunity(getNewOpportunityStatistic.get());
                    opportunityStatistic.setTodayOpportunityAmount(getNewOpportunityTotalAmount.get());
                }
                case THIS_WEEK -> {
                    opportunityStatistic.setThisWeekOpportunity(getNewOpportunityStatistic.get());
                    opportunityStatistic.setThisWeekOpportunityAmount(getNewOpportunityTotalAmount.get());
                }
                case THIS_MONTH -> {
                    opportunityStatistic.setThisMonthOpportunity(getNewOpportunityStatistic.get());
                    opportunityStatistic.setThisMonthOpportunityAmount(getNewOpportunityTotalAmount.get());
                }
                case THIS_YEAR -> {
                    opportunityStatistic.setThisYearOpportunity(getNewOpportunityStatistic.get());
                    opportunityStatistic.setThisYearOpportunityAmount(getNewOpportunityTotalAmount.get());
                }
                }
            } catch (Exception e) {
                log.error(e.getMessage(), e);
            }
        }
        return opportunityStatistic;
    }

    /**
     * 获取新增线索统计
     */
    public Long getNewLeadCount(HomeStatisticSearchWrapperRequest request) {
        return extLeadMapper.selectLeadCount(request, false);
    }

    private HomeStatisticSearchWrapperRequest copyHomeStatisticSearchWrapperRequest(
            HomeStatisticSearchWrapperRequest request) {
        return JSON.parseObject(JSON.toJSONString(request), request.getClass());
    }

    /**
     * 获取商机数量
     */
    public Long getOpportunityCount(HomeStatisticSearchWrapperRequest request) {
        return extOpportunityMapper.selectOpportunityCount(request);
    }

    /**
     * 获取商机总额，空集按零展示。
     */
    public BigDecimal getOpportunityAmount(HomeStatisticSearchWrapperRequest request) {
        return Optional.ofNullable(extOpportunityMapper.selectOpportunityAmount(request)).orElse(BigDecimal.ZERO);
    }

    /**
     * 本期和上期使用同一统计函数，上期查询只修改副本的时间范围。
     */
    public <T extends Number> HomeStatisticSearchResponse<T> getStatisticSearchResponse(
            HomeStatisticSearchWrapperRequest request,
            Function<HomeStatisticSearchWrapperRequest, T> statisticFunction) {
        HomeStatisticSearchResponse<T> response = new HomeStatisticSearchResponse<>();
        Future<T> current = executor.submit(() -> statisticFunction.apply(request));
        try {
            T value = current.get();
            response.setValue(value);

            if (request.comparePeriod()) {
                HomeStatisticSearchWrapperRequest periodRequest = copyHomeStatisticSearchWrapperRequest(request);
                periodRequest.setStartTime(periodRequest.getPeriodStartTime());
                periodRequest.setEndTime(periodRequest.getPeriodEndTime());
                Future<T> previous = executor.submit(() -> statisticFunction.apply(periodRequest));
                response.setPriorPeriodCompareRate(getPriorPeriodCompareRate(value, previous.get()));
            }
        } catch (Exception e) {
            log.error(e.getMessage(), e);
        }
        return response;
    }

    /**
     * 上期为零时没有可比基数。先按十进制求差，避免大额商机间的分差在计算比率前丢失。
     */
    private Double getPriorPeriodCompareRate(Number value, Number periodValue) {
        if (value == null || periodValue == null) {
            return null;
        }
        BigDecimal previous = new BigDecimal(periodValue.toString());
        return previous.signum() == 0 ? null : new BigDecimal(value.toString()).subtract(previous)
                .movePointRight(2).divide(previous, MathContext.DECIMAL128).doubleValue();
    }

    /**
     * 获取部门数据权限
     */
    public DeptDataPermissionDTO getDeptDataPermissionDTO(HomeStatisticBaseSearchRequest request, String permission) {
        if (Strings.CS.equals(request.getSearchType(), BusinessSearchType.DEPARTMENT.name())) {
            DeptDataPermissionDTO deptDataPermission = dataScopeService.getDeptDataPermission(SessionUtils.getUserId(),
                    OrganizationContext.getOrganizationId(), permission);
            if (deptDataPermission.getAll()) {
                // 如果是全部权限，则不需要过滤部门ID
                deptDataPermission.setDeptIds(request.getDeptIds());
            } else if (CollectionUtils.isNotEmpty(deptDataPermission.getDeptIds())) {
                // 如果只有部门权限，则过滤掉没有权限的部门ID
                Set<String> deptIds = request.getDeptIds()
                        .stream()
                        .filter(deptId -> CollectionUtils.isNotEmpty(deptDataPermission.getDeptIds())
                                && deptDataPermission.getDeptIds().contains(deptId))
                        .collect(Collectors.toSet());
                deptDataPermission.setDeptIds(deptIds);
            }
            return deptDataPermission;
        } else if (Strings.CS.equals(request.getSearchType(), BusinessSearchType.ALL.name())) {
            return dataScopeService.getDeptDataPermission(SessionUtils.getUserId(),
                    OrganizationContext.getOrganizationId(), permission);
        } else {
            DeptDataPermissionDTO deptDataPermission = new DeptDataPermissionDTO();
            deptDataPermission.setSelf(true);
            return deptDataPermission;
        }
    }

    public List<BaseTreeNode> getDepartmentTree(String userId, String orgId) {
        Map<String, List<RolePermissionDTO>> dataScopeRoleMap = permissionCache.getRolePermissions(userId, orgId)
                .stream()
                .collect(Collectors.groupingBy(RolePermissionDTO::getDataScope, Collectors.toList()));

        boolean hasAllPermission = dataScopeRoleMap.get(RoleDataScope.ALL.name()) != null;
        boolean hasDeptAndChildPermission = dataScopeRoleMap.get(RoleDataScope.DEPT_AND_CHILD.name()) != null;
        boolean hasDeptCustomPermission = dataScopeRoleMap.get(RoleDataScope.DEPT_CUSTOM.name()) != null;

        if (hasAllPermission || Strings.CS.equals(userId, InternalUser.ADMIN.getValue())) {
            // 如果有全部数据权限，则返回所有部门树
            return departmentService.getTree(orgId);
        }

        if (hasDeptAndChildPermission || hasDeptCustomPermission) {
            List<BaseTreeNode> tree = departmentService.getTree(orgId);
            Set<String> deptIds = new HashSet<>();
            if (hasDeptAndChildPermission) {
                // 查询本部门数据
                OrganizationUser organizationUser = dataScopeService.getOrganizationUser(userId, orgId);
                deptIds.add(organizationUser.getDepartmentId());
            }

            if (hasDeptCustomPermission) {
                // 查看指定部门及其子部门数据
                List<String> customDeptRolesIds = dataScopeRoleMap.get(RoleDataScope.DEPT_CUSTOM.name()).stream()
                        .map(RoleDataScopeDTO::getId)
                        .toList();
                List<String> parentDeptIds = roleService.getDeptIdsByRoleIds(customDeptRolesIds);
                deptIds.addAll(parentDeptIds);
            }
            // 查询子部门数据
            deptIds = new HashSet<>(dataScopeService.getDeptIdsWithChild(tree, deptIds));

            return pruningTree(tree, deptIds);
        }

        return List.of();
    }

    /**
     * 剪枝
     * 从树中移除不在已选部门ID中的节点，同时保留已选部门ID的子节点
     */
    public List<BaseTreeNode> pruningTree(List<BaseTreeNode> tree, Set<String> deptIds) {
        Iterator<BaseTreeNode> iterator = tree.iterator();

        List<BaseTreeNode> addNodes = new ArrayList<>();
        while (iterator.hasNext()) {
            BaseTreeNode node = iterator.next();
            List<BaseTreeNode> children = node.getChildren();
            if (CollectionUtils.isNotEmpty(node.getChildren())) {
                // 递归搜索子节点
                node.setChildren(pruningTree(children, deptIds));
            }
            if (!deptIds.contains(node.getId())) {
                // 如果当前节点不在已选部门ID中，并且没有子部门，则移除该节点
                iterator.remove();
                if (CollectionUtils.isNotEmpty(node.getChildren())) {
                    // 如果当前节点有子部门，则保留子部门
                    addNodes.addAll(node.getChildren());
                }
            }
        }
        tree.addAll(addNodes);
        return tree;
    }

    public boolean isEmptyDeptData(String searchType, DeptDataPermissionDTO deptDataPermission) {
        return Strings.CS.equals(searchType, BusinessSearchType.DEPARTMENT.name())
                && CollectionUtils.isEmpty(deptDataPermission.getDeptIds());
    }
}
