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
import cn.cordys.crm.approval.dto.request.ApprovalTodoPageRequest;
import cn.cordys.crm.approval.dto.response.ApprovalTodoItemResponse;
import cn.cordys.crm.approval.dto.response.ApprovalTodoTypeCount;
import cn.cordys.crm.approval.mapper.ExtApprovalCommentMapper;
import cn.cordys.crm.approval.mapper.ExtApprovalTaskMapper;
import cn.cordys.crm.clue.domain.Clue;
import cn.cordys.crm.contract.domain.Contract;
import cn.cordys.crm.contract.domain.ContractInvoice;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.form.domain.CustomFormData;
import cn.cordys.crm.opportunity.domain.Opportunity;
import cn.cordys.crm.opportunity.domain.OpportunityQuotation;
import cn.cordys.crm.order.domain.Order;
import cn.cordys.crm.system.domain.User;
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
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.Locale;

@Service
public class ApprovalTodoService {

    @Resource
    private BaseMapper<ApprovalTask> approvalTaskMapper;
    @Resource
    private BaseMapper<ApprovalInstance> approvalInstanceMapper;
    @Resource
    private BaseMapper<User> userMapper;
    @Resource
    private BaseMapper<Opportunity> opportunityMapper;
    @Resource
    private BaseMapper<Clue> clueMapper;
    @Resource
    private BaseMapper<Customer> customerMapper;
    @Resource
    private BaseMapper<OpportunityQuotation> quotationMapper;
    @Resource
    private BaseMapper<Contract> contractMapper;
    @Resource
    private BaseMapper<Order> orderMapper;
    @Resource
    private BaseMapper<ContractInvoice> invoiceMapper;
    @Resource
    private BaseMapper<CustomFormData> customFormDataMapper;
    @Resource
    private ExtApprovalTaskMapper extApprovalTaskMapper;
    @Resource
    private ExtApprovalCommentMapper extApprovalCommentMapper;
    @Resource
    private ApprovalFlowService approvalFlowService;

    public Pager<List<ApprovalTodoItemResponse>> getTodoPage(ApprovalTodoPageRequest request, String userId) {
        // 在未登录场景下直接返回空分页数据。
        if (StringUtils.isBlank(userId)) {
            return new Pager<>(Collections.<ApprovalTodoItemResponse>emptyList(), 0, request.getPageSize(),
                    request.getCurrent());
        }

        // 解析资源类型过滤参数，支持 ALL 或具体类型（标准表单或自定义表单 customFormId）。
        ApprovalFormTypeEnum filterType = parseFilterType(request.getResourceType());
        if (!isAllType(request.getResourceType()) && filterType == null) {
            return new Pager<>(Collections.<ApprovalTodoItemResponse>emptyList(), 0, request.getPageSize(),
                    request.getCurrent());
        }

        // 分页查询当前用户待审批任务，并在数据库侧按创建时间倒序返回。
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        List<ApprovalTodoItemResponse> items = extApprovalTaskMapper.selectPendingTasks(
                userId,
                ApprovalState.APPROVING.getId(),
                resolveResourceTypeFilter(filterType, request.getResourceType()),
                StringUtils.trimToNull(request.getKeyword()));
        if (items.isEmpty()) {
            return PageUtils.setPageInfo(page, Collections.<ApprovalTodoItemResponse>emptyList());
        }

        fillSharedPoolInfo(items);
        // 返回分页待办列表。
        return PageUtils.setPageInfo(page, items);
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
        // 在未登录场景下直接返回空分页数据。
        if (StringUtils.isBlank(userId)) {
            return new Pager<>(Collections.<ApprovalTodoItemResponse>emptyList(), 0, request.getPageSize(),
                    request.getCurrent());
        }
        // 解析资源类型过滤参数，支持 ALL 或具体类型。
        ApprovalFormTypeEnum filterType = parseFilterType(request.getResourceType());
        if (!isAllType(request.getResourceType()) && filterType == null) {
            return new Pager<>(Collections.<ApprovalTodoItemResponse>emptyList(), 0, request.getPageSize(),
                    request.getCurrent());
        }
        // 分页查询当前用户已处理任务，并按更新时间倒序返回最新处理记录。
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        String keyword = StringUtils.trimToNull(request.getKeyword());
        List<ApprovalTodoItemResponse> items = extApprovalTaskMapper.selectProcessedTasks(
                userId,
                resolveResourceTypeFilter(filterType, request.getResourceType()),
                keyword);
        fillSharedPoolInfo(items);
        return PageUtils.setPageInfo(page, items);
    }

    public Pager<List<ApprovalTodoItemResponse>> getInitiatedPage(ApprovalTodoPageRequest request, String userId) {
        // 在未登录场景下直接返回空分页数据。
        if (StringUtils.isBlank(userId)) {
            return new Pager<>(Collections.<ApprovalTodoItemResponse>emptyList(), 0, request.getPageSize(),
                    request.getCurrent());
        }
        // 解析资源类型过滤参数，支持 ALL 或具体类型。
        ApprovalFormTypeEnum filterType = parseFilterType(request.getResourceType());
        if (!isAllType(request.getResourceType()) && filterType == null) {
            return new Pager<>(Collections.<ApprovalTodoItemResponse>emptyList(), 0, request.getPageSize(),
                    request.getCurrent());
        }

        // 分页查询当前用户发起的审批实例，并按更新时间倒序返回。
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        String keyword = StringUtils.trimToNull(request.getKeyword());
        List<ApprovalTodoItemResponse> items = extApprovalTaskMapper.selectInitiatedTasks(
                userId,
                resolveResourceTypeFilter(filterType, request.getResourceType()),
                keyword);
        fillSharedPoolInfo(items);
        // 返回分页结果，分页元信息沿用 PageHelper 查询结果。
        return PageUtils.setPageInfo(page, items);
    }

    public Pager<List<ApprovalTodoItemResponse>> getCcPage(ApprovalTodoPageRequest request, String userId) {
        // 在未登录场景下直接返回空分页数据。
        if (StringUtils.isBlank(userId)) {
            return new Pager<>(Collections.<ApprovalTodoItemResponse>emptyList(), 0, request.getPageSize(),
                    request.getCurrent());
        }
        // 解析资源类型过滤参数，支持 ALL 或具体类型。
        ApprovalFormTypeEnum filterType = parseFilterType(request.getResourceType());
        if (!isAllType(request.getResourceType()) && filterType == null) {
            return new Pager<>(Collections.<ApprovalTodoItemResponse>emptyList(), 0, request.getPageSize(),
                    request.getCurrent());
        }

        // 分页查询抄送给当前用户的任务记录，并按更新时间倒序返回。
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        String keyword = StringUtils.trimToNull(request.getKeyword());
        List<ApprovalTodoItemResponse> items = extApprovalTaskMapper.selectCcTasks(
                userId,
                resolveResourceTypeFilter(filterType, request.getResourceType()),
                keyword);
        fillSharedPoolInfo(items);
        return PageUtils.setPageInfo(page, items);
    }

    public Pager<List<ApprovalTodoItemResponse>> getMentionPage(ApprovalTodoPageRequest request, String userId) {
        String organizationId = StringUtils.isBlank(userId) ? null : OrganizationContext.getOrganizationId();
        if (StringUtils.isAnyBlank(userId, organizationId)) {
            return new Pager<>(Collections.<ApprovalTodoItemResponse>emptyList(), 0, request.getPageSize(), request.getCurrent());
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

    private Map<String, String> loadSubmitterNameMap(List<ApprovalInstance> instances) {
        // 提取申请人ID并去重。
        List<String> submitterIds = instances.stream()
                .map(ApprovalInstance::getSubmitterId)
                .filter(StringUtils::isNotBlank)
                .distinct()
                .toList();
        if (submitterIds.isEmpty()) {
            return Collections.emptyMap();
        }
        // 批量查询申请人名称映射。
        return userMapper.selectByIds(submitterIds).stream()
                .collect(Collectors.toMap(User::getId, User::getName, (prev, next) -> prev));
    }

    private Map<ApprovalFormTypeEnum, Map<String, String>> loadResourceNameMap(List<ApprovalInstance> instances) {
        // 先按资源类型分组收集资源ID。
        Map<ApprovalFormTypeEnum, List<String>> typeResourceIds = new EnumMap<>(ApprovalFormTypeEnum.class);
        for (ApprovalInstance instance : instances) {
            ApprovalFormTypeEnum formType = parseFormType(instance.getType());
            if (formType == null || StringUtils.isBlank(instance.getResourceId())) {
                continue;
            }
            typeResourceIds.computeIfAbsent(formType, key -> new ArrayList<>()).add(instance.getResourceId());
        }

        // 按类型批量查询名称并构造统一映射。
        Map<ApprovalFormTypeEnum, Map<String, String>> resourceNameMap = new EnumMap<>(ApprovalFormTypeEnum.class);
        typeResourceIds.forEach((formType, ids) -> {
            List<String> distinctIds = ids.stream().distinct().toList();
            switch (formType) {
            case CLUE -> resourceNameMap.put(formType, clueMapper.selectByIds(distinctIds).stream()
                    .collect(Collectors.toMap(Clue::getId, Clue::getName, (prev, next) -> prev)));
            case CUSTOMER -> resourceNameMap.put(formType, customerMapper.selectByIds(distinctIds).stream()
                    .collect(Collectors.toMap(Customer::getId, Customer::getName, (prev, next) -> prev)));
            case OPPORTUNITY -> resourceNameMap.put(formType, opportunityMapper.selectByIds(distinctIds).stream()
                    .collect(Collectors.toMap(Opportunity::getId, Opportunity::getName, (prev, next) -> prev)));
            case QUOTATION -> resourceNameMap.put(formType, quotationMapper.selectByIds(distinctIds).stream()
                    .collect(Collectors.toMap(OpportunityQuotation::getId, OpportunityQuotation::getName,
                            (prev, next) -> prev)));
            case CONTRACT -> resourceNameMap.put(formType, contractMapper.selectByIds(distinctIds).stream()
                    .collect(Collectors.toMap(Contract::getId, Contract::getName, (prev, next) -> prev)));
            case ORDER -> resourceNameMap.put(formType, orderMapper.selectByIds(distinctIds).stream()
                    .collect(Collectors.toMap(Order::getId, Order::getName, (prev, next) -> prev)));
            case INVOICE -> resourceNameMap.put(formType, invoiceMapper.selectByIds(distinctIds).stream()
                    .collect(Collectors.toMap(ContractInvoice::getId, ContractInvoice::getName, (prev, next) -> prev)));
            case CUSTOM_FORM -> resourceNameMap.put(formType, customFormDataMapper.selectByIds(distinctIds).stream()
                    .collect(Collectors.toMap(CustomFormData::getId, CustomFormData::getName, (prev, next) -> prev)));
            default -> {
                // 无对应资源表，忽略
            }
            }
        });
        return resourceNameMap;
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
        List<String> clueIds = new ArrayList<>();
        for (ApprovalTodoItemResponse item : items) {
            if (StringUtils.isBlank(item.getResourceId())) {
                continue;
            }
            ApprovalFormTypeEnum formType = parseFormType(item.getResourceType());
            if (formType == ApprovalFormTypeEnum.CUSTOMER) {
                customerIds.add(item.getResourceId());
            } else if (formType == ApprovalFormTypeEnum.CLUE) {
                clueIds.add(item.getResourceId());
            }
        }
        if (customerIds.isEmpty() && clueIds.isEmpty()) {
            return;
        }

        // 按类型批量查询，构造 资源ID -> 资源 映射，一次查询同时取到是否在池中与池ID。
        Map<String, Customer> customerMap = customerIds.isEmpty() ? Collections.<String, Customer>emptyMap()
                : customerMapper.selectByIds(customerIds.stream().distinct().toList()).stream()
                        .collect(Collectors.toMap(Customer::getId, Function.identity(), (prev, next) -> prev));
        Map<String, Clue> clueMap = clueIds.isEmpty() ? Collections.<String, Clue>emptyMap()
                : clueMapper.selectByIds(clueIds.stream().distinct().toList()).stream()
                        .collect(Collectors.toMap(Clue::getId, Function.identity(), (prev, next) -> prev));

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
                Clue clue = clueMap.get(item.getResourceId());
                if (clue != null) {
                    item.setInSharedPool(clue.getInSharedPool());
                    item.setPoolId(clue.getPoolId());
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
        return switch (type.toLowerCase(Locale.ROOT)) {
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
        return filterType.name().toLowerCase(Locale.ROOT);
    }

    private Set<String> loadInstanceIdsByResourceName(String resourceName) {
        if (StringUtils.isBlank(resourceName)) {
            return null;
        }
        // 按资源名称模糊匹配资源表，构造资源类型到资源ID的映射。
        Map<ApprovalFormTypeEnum, List<String>> resourceIdsByType = new EnumMap<>(ApprovalFormTypeEnum.class);
        LambdaQueryWrapper<Clue> clueWrapper = new LambdaQueryWrapper<>();
        clueWrapper.like(Clue::getName, resourceName);
        List<String> clueIds = clueMapper.selectListByLambda(clueWrapper).stream()
                .map(Clue::getId).filter(StringUtils::isNotBlank).toList();
        if (!clueIds.isEmpty()) {
            resourceIdsByType.put(ApprovalFormTypeEnum.CLUE, clueIds);
        }
        LambdaQueryWrapper<Customer> customerWrapper = new LambdaQueryWrapper<>();
        customerWrapper.like(Customer::getName, resourceName);
        List<String> customerIds = customerMapper.selectListByLambda(customerWrapper).stream()
                .map(Customer::getId).filter(StringUtils::isNotBlank).toList();
        if (!customerIds.isEmpty()) {
            resourceIdsByType.put(ApprovalFormTypeEnum.CUSTOMER, customerIds);
        }
        LambdaQueryWrapper<Opportunity> opportunityWrapper = new LambdaQueryWrapper<>();
        opportunityWrapper.like(Opportunity::getName, resourceName);
        List<String> opportunityIds = opportunityMapper.selectListByLambda(opportunityWrapper).stream()
                .map(Opportunity::getId).filter(StringUtils::isNotBlank).toList();
        if (!opportunityIds.isEmpty()) {
            resourceIdsByType.put(ApprovalFormTypeEnum.OPPORTUNITY, opportunityIds);
        }
        LambdaQueryWrapper<OpportunityQuotation> quotationWrapper = new LambdaQueryWrapper<>();
        quotationWrapper.like(OpportunityQuotation::getName, resourceName);
        List<String> quotationIds = quotationMapper.selectListByLambda(quotationWrapper).stream()
                .map(OpportunityQuotation::getId).filter(StringUtils::isNotBlank).toList();
        if (!quotationIds.isEmpty()) {
            resourceIdsByType.put(ApprovalFormTypeEnum.QUOTATION, quotationIds);
        }
        LambdaQueryWrapper<Contract> contractWrapper = new LambdaQueryWrapper<>();
        contractWrapper.like(Contract::getName, resourceName);
        List<String> contractIds = contractMapper.selectListByLambda(contractWrapper).stream()
                .map(Contract::getId).filter(StringUtils::isNotBlank).toList();
        if (!contractIds.isEmpty()) {
            resourceIdsByType.put(ApprovalFormTypeEnum.CONTRACT, contractIds);
        }
        LambdaQueryWrapper<Order> orderWrapper = new LambdaQueryWrapper<>();
        orderWrapper.like(Order::getName, resourceName);
        List<String> orderIds = orderMapper.selectListByLambda(orderWrapper).stream()
                .map(Order::getId).filter(StringUtils::isNotBlank).toList();
        if (!orderIds.isEmpty()) {
            resourceIdsByType.put(ApprovalFormTypeEnum.ORDER, orderIds);
        }
        LambdaQueryWrapper<ContractInvoice> invoiceWrapper = new LambdaQueryWrapper<>();
        invoiceWrapper.like(ContractInvoice::getName, resourceName);
        List<String> invoiceIds = invoiceMapper.selectListByLambda(invoiceWrapper).stream()
                .map(ContractInvoice::getId).filter(StringUtils::isNotBlank).toList();
        if (!invoiceIds.isEmpty()) {
            resourceIdsByType.put(ApprovalFormTypeEnum.INVOICE, invoiceIds);
        }
        LambdaQueryWrapper<CustomFormData> customFormWrapper = new LambdaQueryWrapper<>();
        customFormWrapper.like(CustomFormData::getName, resourceName);
        List<String> customFormDataIds = customFormDataMapper.selectListByLambda(customFormWrapper).stream()
                .map(CustomFormData::getId).filter(StringUtils::isNotBlank).toList();
        if (!customFormDataIds.isEmpty()) {
            resourceIdsByType.put(ApprovalFormTypeEnum.CUSTOM_FORM, customFormDataIds);
        }
        if (resourceIdsByType.isEmpty()) {
            return Collections.emptySet();
        }

        // 按资源类型与资源ID反查审批实例ID。
        Set<String> instanceIds = new HashSet<>();
        resourceIdsByType.forEach((formType, resourceIds) -> {
            LambdaQueryWrapper<ApprovalInstance> wrapper = new LambdaQueryWrapper<>();
            wrapper.in(ApprovalInstance::getResourceId, resourceIds);
            if (formType != ApprovalFormTypeEnum.CUSTOM_FORM) {
                // 标准表单类型按 type 别名过滤；自定义表单 type 为 customFormId，直接按 resourceId 匹配
                List<String> aliases = switch (formType) {
                case CLUE -> List.of("clue");
                case CUSTOMER -> List.of("customer");
                case OPPORTUNITY -> List.of("opportunity");
                case QUOTATION -> List.of("quotation", "quote");
                case CONTRACT -> List.of("contract");
                case ORDER -> List.of("order");
                case INVOICE -> List.of("invoice");
                default -> List.of();
                };
                wrapper.in(ApprovalInstance::getType, aliases);
            }
            instanceIds.addAll(approvalInstanceMapper.selectListByLambda(wrapper).stream()
                    .map(ApprovalInstance::getId)
                    .filter(StringUtils::isNotBlank)
                    .toList());
        });
        return instanceIds;
    }

    private Pager<List<ApprovalTodoItemResponse>> buildTaskPageResult(Page<Object> page, List<ApprovalTask> tasks) {
        // 无任务时直接返回空分页数据。
        if (tasks.isEmpty()) {
            return PageUtils.setPageInfo(page, Collections.<ApprovalTodoItemResponse>emptyList());
        }

        // 批量加载任务对应审批实例，避免循环查询实例数据。
        List<String> instanceIds = tasks.stream()
                .map(ApprovalTask::getInstanceId)
                .filter(StringUtils::isNotBlank)
                .distinct()
                .toList();
        Map<String, ApprovalInstance> instanceMap = approvalInstanceMapper.selectByIds(instanceIds).stream()
                .collect(Collectors.toMap(ApprovalInstance::getId, Function.identity(), (prev, next) -> prev));
        if (instanceMap.isEmpty()) {
            return PageUtils.setPageInfo(page, Collections.<ApprovalTodoItemResponse>emptyList());
        }

        // 预加载申请人名称和资源名称映射，减少组装阶段的重复计算。
        List<ApprovalInstance> instances = tasks.stream()
                .map(task -> instanceMap.get(task.getInstanceId()))
                .filter(Objects::nonNull)
                .toList();
        Map<String, String> submitterMap = loadSubmitterNameMap(instances);
        Map<ApprovalFormTypeEnum, Map<String, String>> resourceNameMap = loadResourceNameMap(instances);

        // 逐条组装审批任务分页结果并回填审批操作和数据结果字段。
        List<ApprovalTodoItemResponse> list = new ArrayList<>(tasks.size());
        for (ApprovalTask task : tasks) {
            ApprovalInstance instance = instanceMap.get(task.getInstanceId());
            if (instance == null) {
                continue;
            }
            ApprovalFormTypeEnum formType = parseFormType(instance.getType());
            if (formType == null) {
                continue;
            }
            String resourceName = Optional.ofNullable(resourceNameMap.get(formType))
                    .map(map -> map.get(instance.getResourceId()))
                    .orElse(StringUtils.EMPTY);
            ApprovalTodoItemResponse item = new ApprovalTodoItemResponse();
            item.setResourceId(instance.getResourceId());
            item.setResourceName(resourceName);
            item.setResourceType(formType.name());
            item.setApplicant(submitterMap.get(instance.getSubmitterId()));
            item.setSubmitTime(instance.getSubmitTime());
            item.setApprovalOperation(StringUtils.defaultIfBlank(task.getAction(), task.getStatus()));
            item.setDataResult(instance.getApprovalStatus());
            item.setApprovalTaskId(task.getId());
            item.setApprovalNodeId(task.getNodeId());
            item.setApprovalInstanceId(task.getInstanceId());
            item.setApprovalId(task.getApproverId());
            list.add(item);
        }
        // 返回分页结果，分页元信息沿用 PageHelper 查询结果。
        return PageUtils.setPageInfo(page, list);
    }

}
