package cn.cordys.crm.approval.service;

import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.pager.PageUtils;
import cn.cordys.common.pager.Pager;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.approval.constants.ApprovalFormTypeEnum;
import cn.cordys.crm.approval.constants.ApprovalState;
import cn.cordys.crm.approval.constants.ApprovalStatus;
import cn.cordys.crm.approval.constants.ApprovalTaskType;
import cn.cordys.crm.approval.domain.ApprovalInstance;
import cn.cordys.crm.approval.domain.ApprovalTask;
import cn.cordys.crm.approval.dto.request.ApprovalTaskPageRequest;
import cn.cordys.crm.approval.dto.request.ApprovalTodoPageRequest;
import cn.cordys.crm.approval.dto.response.ApprovalTodoItemResponse;
import cn.cordys.crm.approval.dto.response.ApprovalTodoTypeCount;
import cn.cordys.crm.approval.mapper.ExtApprovalCommentMapper;
import cn.cordys.crm.approval.mapper.ExtApprovalTaskMapper;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.lead.domain.Lead;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import jakarta.annotation.Resource;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 按当前用户的审批角色查询任务和统计数量，并在业务资源删除后清理待办。
 */
@Service
public class ApprovalTodoService {

    @Resource
    private BaseMapper<ApprovalTask> approvalTaskMapper;
    @Resource
    private BaseMapper<ApprovalInstance> approvalInstanceMapper;
    @Resource
    private BaseMapper<Lead> leadMapper;
    @Resource
    private BaseMapper<Customer> customerMapper;
    @Resource
    private ExtApprovalTaskMapper extApprovalTaskMapper;
    @Resource
    private ExtApprovalCommentMapper extApprovalCommentMapper;
    @Resource
    private ApprovalFlowService approvalFlowService;

    public Pager<List<ApprovalTodoItemResponse>> getTodoPage(ApprovalTodoPageRequest request, String userId) {
        return queryApproverPage(request, userId, true);
    }

    /**
     * 待我审批统计。返回 key 与 {@link ApprovalFlowService#getFlowFormOptions} 保持一致：
     * 标准表单为 clue/customer/opportunity/quotation/contract/invoice/order，自定义表单为 customFormId；
     * value 为对应待审批数量，无待处理的表单返回 0。
     */
    public Map<String, Integer> getPendingCount(String userId) {
        // 未登录用户直接返回空统计。
        if (StringUtils.isBlank(userId)) {
            return Collections.emptyMap();
        }
        String organizationId = OrganizationContext.getOrganizationId();
        // 以配置了审批流的表单枚举为准，保证返回 key 与 getFlowFormOptions 一致。
        List<OptionDTO> options = StringUtils.isBlank(organizationId)
                ? List.of()
                : approvalFlowService.getFlowFormOptions(organizationId);
        // 单次聚合查询按资源类型统计待我审批（含标准与自定义类型），避免逐表单N+1。
        List<ApprovalTodoTypeCount> counts = extApprovalTaskMapper.countPendingGroupByType(userId,
                ApprovalState.APPROVING.getId());
        Map<String, Integer> rawCounts = new HashMap<>();
        if (CollectionUtils.isNotEmpty(counts)) {
            for (ApprovalTodoTypeCount item : counts) {
                rawCounts.put(item.getType(), Optional.ofNullable(item.getCount()).orElse(0));
            }
        }
        Map<String, Integer> formCounts = new LinkedHashMap<>(options.size());
        for (OptionDTO option : options) {
            formCounts.put(option.getIdAsString(), rawCounts.getOrDefault(option.getIdAsString(), 0));
        }
        return formCounts;
    }

    public Pager<List<ApprovalTodoItemResponse>> getProcessedPage(ApprovalTodoPageRequest request, String userId) {
        return queryApproverPage(request, userId, false);
    }

    /**
     * 精确查询只允许当前组织内本人可见的任务。在开启分页前核实组织，缺少范围时不得回退到普通列表。
     */
    private Pager<List<ApprovalTodoItemResponse>> queryApproverPage(ApprovalTodoPageRequest request, String userId,
            boolean pending) {
        List<String> taskIds = request instanceof ApprovalTaskPageRequest taskPage ? taskPage.getTaskIds() : null;
        String orgId = taskIds == null || StringUtils.isBlank(userId) ? null : OrganizationContext.getOrganizationId();
        if (taskIds != null && (taskIds.isEmpty() || StringUtils.isBlank(orgId))) {
            return emptyPage(request);
        }
        return queryTaskPage(request, userId, (type, keyword) -> pending
                ? extApprovalTaskMapper.selectPendingTasks(userId, ApprovalState.APPROVING.getId(), type, keyword,
                        taskIds, orgId)
                : extApprovalTaskMapper.selectProcessedTasks(userId, type, keyword, taskIds, orgId));
    }

    public Pager<List<ApprovalTodoItemResponse>> getInitiatedPage(ApprovalTodoPageRequest request, String userId) {
        return queryTaskPage(request, userId,
                (type, keyword) -> extApprovalTaskMapper.selectInitiatedTasks(userId, type, keyword));
    }

    public Pager<List<ApprovalTodoItemResponse>> getCcPage(ApprovalTodoPageRequest request, String userId) {
        return queryTaskPage(request, userId,
                (type, keyword) -> extApprovalTaskMapper.selectCcTasks(userId, type, keyword));
    }

    /**
     * 统一处理审批任务的筛选和分页。回调只查询当前页，避免公海信息查询先消耗 PageHelper 的分页参数。
     *
     * @param request 当前页码、页大小及筛选条件
     * @param userId 当前用户，未登录时不执行查询
     * @param query 按资源类型和关键词查询相应的任务列表
     * @return 保留原查询总数并回填公海、线索池信息的分页结果
     */
    private Pager<List<ApprovalTodoItemResponse>> queryTaskPage(ApprovalTodoPageRequest request, String userId,
            BiFunction<String, String, List<ApprovalTodoItemResponse>> query) {
        if (StringUtils.isBlank(userId)) {
            return emptyPage(request);
        }
        String resourceType = request.getResourceType();
        ApprovalFormTypeEnum filterType = parseFilterType(resourceType);
        if (!isAllType(resourceType) && filterType == null) {
            return emptyPage(request);
        }
        String type = resolveResourceTypeFilter(filterType, resourceType);
        String keyword = StringUtils.trimToNull(request.getKeyword());
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        List<ApprovalTodoItemResponse> items = query.apply(type, keyword);
        fillSharedPoolInfo(items);
        return PageUtils.setPageInfo(page, items);
    }

    private Pager<List<ApprovalTodoItemResponse>> emptyPage(ApprovalTodoPageRequest request) {
        return new Pager<>(Collections.emptyList(), 0, request.getPageSize(), request.getCurrent());
    }

    public Pager<List<ApprovalTodoItemResponse>> getMentionPage(ApprovalTodoPageRequest request, String userId) {
        String organizationId = StringUtils.isBlank(userId) ? null : OrganizationContext.getOrganizationId();
        if (StringUtils.isAnyBlank(userId, organizationId)) {
            return emptyPage(request);
        }
        ApprovalFormTypeEnum filterType = parseFilterType(request.getResourceType());
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        List<ApprovalTodoItemResponse> items = extApprovalCommentMapper.selectMentionTodos(
                userId, organizationId, resolveResourceTypeFilter(filterType, request.getResourceType()),
                StringUtils.trimToNull(request.getKeyword()));
        fillSharedPoolInfo(items);
        return PageUtils.setPageInfo(page, items);
    }

    public void deleteApprovalTaskByInstanceId(String approvalInstanceId) {
        // 实例ID为空时不执行删除。
        if (StringUtils.isBlank(approvalInstanceId)) {
            return;
        }
        // 按审批实例ID删除审批任务。
        approvalTaskMapper.deleteByLambda(new LambdaQueryWrapper<ApprovalTask>()
                .eq(ApprovalTask::getInstanceId, approvalInstanceId));
    }

    public void deleteApprovalTaskByInstanceIds(List<String> approvalInstanceIds) {
        // 实例ID集合为空时不执行删除。
        if (approvalInstanceIds == null || approvalInstanceIds.isEmpty()) {
            return;
        }
        // 过滤空白实例ID并批量删除审批任务。
        List<String> validInstanceIds = approvalInstanceIds.stream()
                .filter(StringUtils::isNotBlank)
                .distinct()
                .toList();
        if (validInstanceIds.isEmpty()) {
            return;
        }
        approvalTaskMapper.deleteByLambda(new LambdaQueryWrapper<ApprovalTask>()
                .in(ApprovalTask::getInstanceId, validInstanceIds));
    }

    /**
     * 资源被删除后, 清理其对应的审批待办。
     * <p>
     * 只删除待处理的任务(状态为审批中且非抄送), 已处理任务和抄送等其他记录保留作为审批历史;
     * 与待办列表 {@link #getTodoPage} 的口径一致。
     *
     * @param resourceIds 被删除的资源ID集合
     */
    public void deletePendingTasksByResourceIds(List<String> resourceIds) {
        // 资源ID集合为空时不执行删除。
        List<String> validResourceIds = resourceIds == null ? List.of()
                : resourceIds.stream().filter(StringUtils::isNotBlank).distinct().toList();
        if (validResourceIds.isEmpty()) {
            return;
        }
        // 资源通过审批实例间接关联审批任务, 先按资源ID反查审批实例。
        List<String> instanceIds = approvalInstanceMapper
                .selectListByLambda(new LambdaQueryWrapper<ApprovalInstance>()
                        .in(ApprovalInstance::getResourceId, validResourceIds))
                .stream()
                .map(ApprovalInstance::getId)
                .filter(StringUtils::isNotBlank)
                .distinct()
                .toList();
        if (instanceIds.isEmpty()) {
            return;
        }
        // 只删除待处理的任务, 已处理和抄送等其他任务保留。
        LambdaQueryWrapper<ApprovalTask> taskWrapper = new LambdaQueryWrapper<ApprovalTask>()
                .in(ApprovalTask::getInstanceId, instanceIds)
                .eq(ApprovalTask::getStatus, ApprovalStatus.APPROVING);
        taskWrapper.nq(ApprovalTask::getType, ApprovalTaskType.CC);
        approvalTaskMapper.deleteByLambda(taskWrapper);
    }

    /**
     * 回填客户/线索的公海（线索池）信息：是否在公海（线索池）中、所属公海（线索池）ID。
     * 仅客户、线索类型需要这些字段，其他类型保持为空；资源已删除时同样保持为空。
     *
     * @param items 待回填的分页数据
     */
    private void fillSharedPoolInfo(List<ApprovalTodoItemResponse> items) {
        if (CollectionUtils.isEmpty(items)) {
            return;
        }
        // 先按类型收集资源ID，避免对无关类型做多余查询。
        List<String> customerIds = new ArrayList<>();
        List<String> leadIds = new ArrayList<>();
        for (ApprovalTodoItemResponse item : items) {
            if (StringUtils.isBlank(item.getResourceId())) {
                continue;
            }
            ApprovalFormTypeEnum formType = parseFormType(item.getResourceType());
            if (formType == ApprovalFormTypeEnum.CUSTOMER) {
                customerIds.add(item.getResourceId());
            } else if (formType == ApprovalFormTypeEnum.CLUE) {
                leadIds.add(item.getResourceId());
            }
        }
        if (customerIds.isEmpty() && leadIds.isEmpty()) {
            return;
        }

        // 按类型批量查询，构造 资源ID -> 资源 映射，一次查询同时取到是否在池中与池ID。
        Map<String, Customer> customerMap = customerIds.isEmpty() ? Collections.<String, Customer>emptyMap()
                : customerMapper.selectByIds(customerIds.stream().distinct().toList()).stream()
                        .collect(Collectors.toMap(Customer::getId, Function.identity(), (prev, next) -> prev));
        Map<String, Lead> leadMap = leadIds.isEmpty() ? Collections.<String, Lead>emptyMap()
                : leadMapper.selectByIds(leadIds.stream().distinct().toList()).stream()
                        .collect(Collectors.toMap(Lead::getId, Function.identity(), (prev, next) -> prev));

        // 回填标记与池ID。
        for (ApprovalTodoItemResponse item : items) {
            ApprovalFormTypeEnum formType = parseFormType(item.getResourceType());
            if (formType == ApprovalFormTypeEnum.CUSTOMER) {
                Customer customer = customerMap.get(item.getResourceId());
                if (customer != null) {
                    item.setInSharedPool(customer.getInSharedPool());
                    item.setPoolId(customer.getPoolId());
                }
            } else if (formType == ApprovalFormTypeEnum.CLUE) {
                Lead lead = leadMap.get(item.getResourceId());
                if (lead != null) {
                    item.setInSharedPool(lead.getInSharedPool());
                    item.setPoolId(lead.getPoolId());
                }
            }
        }
    }

    private ApprovalFormTypeEnum parseFormType(String type) {
        if (StringUtils.isBlank(type)) {
            return null;
        }
        // 优先按枚举名匹配（如 QUOTATION/CONTRACT/ORDER/INVOICE）。
        for (ApprovalFormTypeEnum formType : ApprovalFormTypeEnum.values()) {
            if (Strings.CI.equals(formType.name(), type)) {
                return formType;
            }
        }
        // 兼容旧值或别名写法。
        return switch (type.toLowerCase()) {
        case "clue" -> ApprovalFormTypeEnum.CLUE;
        case "customer" -> ApprovalFormTypeEnum.CUSTOMER;
        case "opportunity" -> ApprovalFormTypeEnum.OPPORTUNITY;
        case "quotation" -> ApprovalFormTypeEnum.QUOTATION;
        case "contract" -> ApprovalFormTypeEnum.CONTRACT;
        case "order" -> ApprovalFormTypeEnum.ORDER;
        case "invoice" -> ApprovalFormTypeEnum.INVOICE;
        default -> ApprovalFormTypeEnum.CUSTOM_FORM; // 非标准值视为自定义表单(customFormId)
        };
    }

    private boolean isAllType(String resourceType) {
        return StringUtils.isBlank(resourceType) || Strings.CS.equals(resourceType, "ALL");
    }

    private ApprovalFormTypeEnum parseFilterType(String resourceType) {
        if (isAllType(resourceType)) {
            return null;
        }
        return parseFormType(resourceType);
    }

    /**
     * 构造按资源类型过滤的实际 type 值。标准表单按枚举码（如 quotation/contract/order/invoice）过滤；
     * 自定义表单类型不在枚举值中，需直接使用 customFormId 过滤。
     *
     * @param filterType   解析后的类型，ALL 时为 null
     * @param resourceType 原始的过滤入参
     */
    private String resolveResourceTypeFilter(ApprovalFormTypeEnum filterType, String resourceType) {
        if (filterType == null) {
            return null;
        }
        if (filterType == ApprovalFormTypeEnum.CUSTOM_FORM) {
            // 自定义表单：type 存的是 customFormId，直接用入参原样过滤
            return resourceType;
        }
        return filterType.name().toLowerCase();
    }
}
