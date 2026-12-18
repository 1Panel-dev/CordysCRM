package cn.cordys.crm.order.service;

import cn.cordys.aspectj.annotation.OperationLog;
import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.aspectj.constants.LogType;
import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.aspectj.dto.LogContextInfo;
import cn.cordys.aspectj.dto.LogDTO;
import cn.cordys.common.constants.BusinessModuleField;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.domain.BaseResourceSubField;
import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.dto.ResourceTabEnableDTO;
import cn.cordys.common.dto.RolePermissionDTO;
import cn.cordys.common.dto.UserDeptDTO;
import cn.cordys.common.dto.condition.BaseCondition;
import cn.cordys.common.dto.stage.CirculationFieldValue;
import cn.cordys.common.dto.stage.StageConfigResponse;
import cn.cordys.common.dto.stage.StageSortRequest;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.formula.SerialNumberFormulaService;
import cn.cordys.common.mapper.CommonMapper;
import cn.cordys.common.pager.PageUtils;
import cn.cordys.common.pager.PagerWithOption;
import cn.cordys.common.permission.PermissionCache;
import cn.cordys.common.permission.PermissionUtils;
import cn.cordys.common.resolver.field.AbstractModuleFieldResolver;
import cn.cordys.common.resolver.field.ModuleFieldResolverFactory;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.service.BaseService;
import cn.cordys.common.statistic.ListStatisticRequest;
import cn.cordys.common.statistic.ListStatisticService;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.uid.SerialNumGenerator;
import cn.cordys.common.uid.utils.EnumUtils;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.common.util.JSON;
import cn.cordys.common.util.Translator;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.approval.annotation.HitApproval;
import cn.cordys.crm.approval.aspect.HitApprovalAspect;
import cn.cordys.crm.approval.constants.ApprovalFormTypeEnum;
import cn.cordys.crm.approval.constants.ApprovalStatus;
import cn.cordys.crm.approval.constants.ExecuteTimingEnum;
import cn.cordys.crm.approval.dto.ResourceApprovalFieldUpdateParam;
import cn.cordys.crm.approval.dto.ResourceApprovalPostUpdateParam;
import cn.cordys.crm.approval.dto.ResourceSnapshotApprovalParam;
import cn.cordys.crm.approval.handler.ApprovalResourceHandler;
import cn.cordys.crm.approval.service.ApprovalFlowService;
import cn.cordys.crm.approval.service.ApprovalResourceService;
import cn.cordys.crm.approval.service.ApprovalTodoService;
import cn.cordys.crm.contract.domain.Contract;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.order.domain.Order;
import cn.cordys.crm.order.domain.OrderField;
import cn.cordys.crm.order.domain.OrderFieldBlob;
import cn.cordys.crm.order.domain.OrderSnapshot;
import cn.cordys.crm.order.dto.request.OrderAddRequest;
import cn.cordys.crm.order.dto.request.OrderApprovalSnapshotRequest;
import cn.cordys.crm.order.dto.request.OrderPageRequest;
import cn.cordys.crm.order.dto.request.OrderStageRequest;
import cn.cordys.crm.order.dto.request.OrderUpdateRequest;
import cn.cordys.crm.order.dto.response.OrderGetResponse;
import cn.cordys.crm.order.dto.response.OrderListResponse;
import cn.cordys.crm.order.dto.response.OrderStatisticResponse;
import cn.cordys.crm.order.mapper.ExtOrderMapper;
import cn.cordys.crm.order.mapper.ExtOrderStageConfigMapper;
import cn.cordys.crm.system.constants.CirculationFieldValueTypeEnum;
import cn.cordys.crm.system.constants.CirculationTypeEnum;
import cn.cordys.crm.system.constants.ImportType;
import cn.cordys.crm.system.constants.NotificationConstants;
import cn.cordys.crm.system.constants.SheetKey;
import cn.cordys.crm.system.domain.StageAdvancedConfig;
import cn.cordys.crm.system.dto.field.SerialNumberField;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.dto.request.ImportRequest;
import cn.cordys.crm.system.dto.request.ResourceBatchEditRequest;
import cn.cordys.crm.system.dto.response.BatchAffectReasonResponse;
import cn.cordys.crm.system.dto.response.ImportResponse;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.excel.CustomImportAfterDoConsumer;
import cn.cordys.crm.system.excel.handler.CustomHeadColWidthStyleStrategy;
import cn.cordys.crm.system.excel.handler.CustomTemplateWriteHandler;
import cn.cordys.crm.system.excel.listener.CustomFieldCheckEventListener;
import cn.cordys.crm.system.excel.listener.CustomFieldImportEventListener;
import cn.cordys.crm.system.excel.listener.CustomFieldMergeCellEventListener;
import cn.cordys.crm.system.mapper.ExtStageAdvancedConfigMapper;
import cn.cordys.crm.system.notice.CommonNoticeSendService;
import cn.cordys.crm.system.notice.common.NoticeSendContext;
import cn.cordys.crm.system.service.LogService;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.crm.system.service.ModuleFormService;
import cn.cordys.crm.system.service.RichTextImageService;
import cn.cordys.crm.system.service.StageAdvancedConfigService;
import cn.cordys.crm.system.service.StatisticFieldService;
import cn.cordys.crm.system.service.StatisticFieldService.StatisticHostScope;
import cn.cordys.excel.utils.EasyExcelExporter;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import cn.idev.excel.FastExcelFactory;
import cn.idev.excel.enums.CellExtraTypeEnum;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.apache.ibatis.session.ExecutorType;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.SqlSessionUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.core.type.TypeReference;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional(rollbackFor = Exception.class)
@Slf4j
public class OrderService implements ApprovalResourceHandler {

    @Resource
    private SerialNumberFormulaService serialNumberFormulaService;
    @Resource
    private OrderFieldService orderFieldService;
    @Resource
    private StatisticFieldService statisticFieldService;
    @Resource
    private BaseMapper<Order> orderMapper;
    @Resource
    private BaseService baseService;
    @Resource
    private ModuleFormService moduleFormService;
    @Resource
    private BaseMapper<OrderSnapshot> snapshotBaseMapper;
    @Resource
    private RichTextImageService richTextImageService;
    @Resource
    private TransactionTemplate transactionTemplate;
    @Resource
    private ExtOrderMapper extOrderMapper;
    @Resource
    private ModuleFormCacheService moduleFormCacheService;
    @Resource
    private ListStatisticService listStatisticService;
    @Resource
    private PermissionCache permissionCache;
    @Resource
    private BaseMapper<Customer> customerMapper;
    @Resource
    private BaseMapper<Contract> contractMapper;
    @Resource
    private LogService logService;
    @Resource
    private ExtOrderStageConfigMapper extOrderStageConfigMapper;
    @Resource
    private BaseMapper<Customer> customerBaseMapper;
    @Resource
    private ApprovalFlowService approvalFlowService;
    @Resource
    private ApprovalTodoService approvalTodoService;
    @Resource
    private StageAdvancedConfigService stageAdvancedConfigService;
    @Resource
    private ExtStageAdvancedConfigMapper extStageAdvancedConfigMapper;
    @Resource
    private BaseMapper<OrderField> orderFieldMapper;
    @Resource
    private BaseMapper<OrderFieldBlob> orderFieldBlobMapper;
    @Resource
    private SqlSessionFactory sqlSessionFactory;
    @Resource
    private SerialNumGenerator serialNumGenerator;
    @Resource
    private CommonNoticeSendService commonNoticeSendService;

    private static final BigDecimal MAX_AMOUNT = new BigDecimal("9999999999");
    public static final Long DEFAULT_POS = 1L;

    /**
     * 新建订单
     */
    @OperationLog(module = LogModule.ORDER_INDEX, type = LogType.ADD)
    @HitApproval(formKey = FormKey.ORDER, executeType = ExecuteTimingEnum.CREATE, operatorId = "{#operatorId}")
    public Order add(OrderAddRequest request, String operatorId, String orgId) {
        List<BaseModuleFieldValue> moduleFields = request.getModuleFields();
        ModuleFormConfigDTO moduleFormConfigDTO = request.getModuleFormConfigDTO();
        if (moduleFormConfigDTO == null) {
            throw new GenericException(Translator.get("order.form.config.required"));
        }
        List<StageConfigResponse> stageConfigList = extOrderStageConfigMapper.getStageConfigList(orgId);
        Long nextPos = getNextPos(orgId, stageConfigList.getFirst().getId());
        ModuleFormConfigDTO saveModuleFormConfigDTO = JSON.parseObject(JSON.toJSONString(moduleFormConfigDTO),
                ModuleFormConfigDTO.class);
        Order order = new Order();
        BeanUtils.copyBean(order, request);
        if (StringUtils.isBlank(order.getOwner())) {
            order.setOwner(operatorId);
        }
        order.setId(IDGenerator.nextStr());
        order.setStage(stageConfigList.getFirst().getId());
        order.setPos(nextPos);
        order.setApprovalStatus(ApprovalStatus.NONE.name());
        order.setOrganizationId(orgId);
        order.setCreateTime(System.currentTimeMillis());
        order.setCreateUser(operatorId);
        order.setUpdateTime(System.currentTimeMillis());
        order.setUpdateUser(operatorId);
        order.setApproved(false);

        //判断总金额
        setAmount(request.getAmount(), order);

        //自定义字段
        orderFieldService.saveModuleField(order, orgId, operatorId, moduleFields, false);
        orderMapper.insert(order);

        // 统计字段: 本条记录刚建好, 先按各统计字段的空值口径把值行落一次
        statisticFieldService.refreshDataStatisticFields(FormKey.ORDER.getKey(), order.getId(), orgId);
        // 统计字段: 新数据可能关联到了别的表单记录, 被关联记录的统计值要跟着重算
        statisticFieldService.refreshByRelatedDataChange(FormKey.ORDER.getKey(), order.getId(), orgId);
        baseService.handleAddLogWithSubTable(order, moduleFields, Translator.get("products_info"), moduleFormConfigDTO);

        // 保存表单配置快照
        List<BaseModuleFieldValue> resolveFieldValues = moduleFormService.resolveSnapshotFields(moduleFields,
                moduleFormConfigDTO, orderFieldService, order.getId());
        OrderGetResponse response = get(order, resolveFieldValues, moduleFormConfigDTO);
        saveSnapshot(order, saveModuleFormConfigDTO, response);

        // 消息通知
        commonNoticeSendService.sendNoticeByConfig(NotificationConstants.Module.ORDER,
                NotificationConstants.Event.ORDER_ADD, operatorId, orgId, true, true,
                null, null, order, moduleFields);

        return order;
    }

    private Long getNextPos(String orgId, String stage) {
        Long pos = extOrderMapper.selectNextPos(orgId, stage);
        return pos == null ? 1 : pos + 1;
    }

    /**
     * 保存订单快照
     */
    private void syncBusinessSnapshot(String orgId, OrderSnapshot snapshot) {
        richTextImageService.syncBusinessSnapshot(orgId, snapshot.getOrderId(), snapshot.getId(),
                snapshot.getOrderValue(), snapshot.getOrderProp());
    }

    private void deleteBusinessSnapshots(LambdaQueryWrapper<OrderSnapshot> query) {
        deleteBusinessSnapshots(query, OrganizationContext.getOrganizationId());
    }

    private void deleteBusinessSnapshots(LambdaQueryWrapper<OrderSnapshot> query, String orgId) {
        List<OrderSnapshot> snapshots = snapshotBaseMapper.selectListByLambda(query);
        snapshotBaseMapper.deleteByLambda(query);
        snapshots.forEach(snapshot -> richTextImageService.removeBusinessSnapshot(orgId, snapshot.getId()));
    }


    private void saveSnapshot(Order order, ModuleFormConfigDTO moduleFormConfigDTO, OrderGetResponse response) {
        //移除response中moduleFields 集合里 的 BaseModuleFieldValue 的 fieldId="products"的数据，避免快照数据过大
        if (CollectionUtils.isNotEmpty(response.getModuleFields())) {
            response.setModuleFields(response.getModuleFields().stream()
                    .filter(field -> (field.getFieldValue() != null
                            && StringUtils.isNotBlank(field.getFieldValue().toString())
                            && !"[]".equals(field.getFieldValue().toString())))
                    .toList());
        }
        OrderSnapshot snapshot = new OrderSnapshot();
        snapshot.setId(IDGenerator.nextStr());
        snapshot.setOrderId(order.getId());
        snapshot.setOrderProp(JSON.toJSONString(moduleFormConfigDTO));
        snapshot.setOrderValue(JSON.toJSONString(response));
        snapshotBaseMapper.insert(snapshot);
        syncBusinessSnapshot(order.getOrganizationId(), snapshot);
    }

    private OrderGetResponse get(Order order, List<BaseModuleFieldValue> orderFields,
            ModuleFormConfigDTO orderFormConfig) {
        OrderGetResponse orderGetResponse = BeanUtils.copyBean(new OrderGetResponse(), order);
        orderGetResponse = baseService.setCreateUpdateOwnerUserName(orderGetResponse);

        String id = order.getId();
        // 获取模块字段
        moduleFormService.processBusinessFieldValues(orderGetResponse, orderFields, orderFormConfig);
        orderFields = orderFieldService.setBusinessRefFieldValue(List.of(orderGetResponse),
                moduleFormService.getFlattenFormFields(FormKey.ORDER.getKey(), order.getOrganizationId()),
                new HashMap<>(Map.of(id, orderFields))).get(id);

        Map<String, List<OptionDTO>> optionMap = moduleFormService.getOptionMap(orderFormConfig, orderFields);

        // 补充负责人选项
        List<OptionDTO> ownerFieldOption = moduleFormService.getBusinessFieldOption(orderGetResponse,
                OrderGetResponse::getOwner, OrderGetResponse::getOwnerName);
        optionMap.put(BusinessModuleField.ORDER_OWNER.getBusinessKey(), ownerFieldOption);

        Customer customer = customerMapper.selectByPrimaryKey(order.getCustomerId());
        Contract contract = contractMapper.selectByPrimaryKey(order.getContractId());

        Map<String, String> stageNameMap = extOrderStageConfigMapper.getStageConfigList(order.getOrganizationId())
                .stream()
                .collect(Collectors.toMap(StageConfigResponse::getId,
                        StageConfigResponse::getName));
        orderGetResponse.setStageName(stageNameMap.get(order.getStage()));

        if (customer != null) {
            orderGetResponse.setCustomerName(customer.getName());
            optionMap.put(BusinessModuleField.ORDER_CUSTOMER.getBusinessKey(),
                    Collections.singletonList(new OptionDTO(customer.getId(), customer.getName())));
        }
        if (contract != null) {
            orderGetResponse.setContractName(contract.getName());
            optionMap.put(BusinessModuleField.ORDER_CONTRACT.getBusinessKey(),
                    Collections.singletonList(new OptionDTO(contract.getId(), contract.getName())));
        }

        orderGetResponse.setOptionMap(optionMap);
        orderGetResponse.setModuleFields(orderFields);

        if (orderGetResponse.getOwner() != null) {
            UserDeptDTO userDeptDTO = baseService.getUserDeptMapByUserId(orderGetResponse.getOwner(),
                    order.getOrganizationId());
            if (userDeptDTO != null) {
                orderGetResponse.setDepartmentId(userDeptDTO.getDeptId());
                orderGetResponse.setDepartmentName(userDeptDTO.getDeptName());
            }
        }

        // 附件信息
        orderGetResponse.setAttachmentMap(moduleFormService.getAttachmentMap(orderFormConfig, orderFields));
        return orderGetResponse;
    }

    /**
     * 获取订单详情
     */
    public OrderGetResponse get(String id, String orgId) {
        Order order = orderMapper.selectByPrimaryKey(id);
        // 获取模块字段
        ModuleFormConfigDTO orderFormConfig = getFormConfig(order.getOrganizationId());
        List<BaseModuleFieldValue> orderFields = orderFieldService.getModuleFieldValuesByResourceId(id);
        OrderGetResponse getResponse = get(order, orderFields, orderFormConfig);
        if (Strings.CI.equals(getResponse.getApprovalStatus(), ApprovalStatus.APPROVING.name())) {
            Map<String, Boolean> firstNodeApproved = baseService
                    .getApprovingResourceFirstNodeApproved(List.of(getResponse.getId()), orgId);
            getResponse.setFirstApproved(firstNodeApproved.get(getResponse.getId()));
            getResponse.setSubmitterId(baseService.getApprovingResourceSubmitterId(getResponse.getId()));
        }
        return getResponse;
    }

    /**
     * 获取订单详情（⚠️反射调用; 勿修改入参, 返回, 方法名!）
     *
     * @param id 订单ID
     * @return 订单详情
     */
    public OrderGetResponse getSimple(String id) {
        Order order = orderMapper.selectByPrimaryKey(id);
        if (order == null) {
            return null;
        }
        OrderGetResponse response = BeanUtils.copyBean(new OrderGetResponse(), order);
        List<BaseModuleFieldValue> fvs = orderFieldService.getModuleFieldValuesByResourceId(id);
        ModuleFormConfigDTO orderFormConfig = getFormConfig(order.getOrganizationId());
        moduleFormService.processBusinessFieldValues(response, fvs, orderFormConfig);
        // 部门信息
        if (response.getOwner() != null) {
            response.setDepartmentId(baseService.getDeptIdByUserId(response.getOwner(), order.getOrganizationId()));
        }
        return response;
    }

    /**
     * 获取字段详情 (⚠️反射调用; 勿修改入参, 返回, 方法名!)
     *
     * @param id 订单ID
     * @return 订单详情
     */
    public OrderGetResponse getFieldValues(String id) {
        OrderGetResponse response = new OrderGetResponse();
        Order order = orderMapper.selectByPrimaryKey(id);
        if (order == null) {
            return null;
        }
        LambdaQueryWrapper<OrderSnapshot> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(OrderSnapshot::getOrderId, id);
        OrderSnapshot snapshot = snapshotBaseMapper.selectListByLambda(wrapper).stream().findFirst().orElse(null);
        if (snapshot != null) {
            response = JSON.parseObject(snapshot.getOrderValue(), OrderGetResponse.class);
            if (StringUtils.isNotBlank(order.getCustomerId())) {
                Customer customer = customerBaseMapper.selectByPrimaryKey(order.getCustomerId());
                if (customer != null) {
                    response.setInCustomerPool(customer.getInSharedPool());
                    response.setPoolId(customer.getPoolId());
                }
            }
        }
        return response;
    }

    /**
     * 批量获取订单详情 (用于数据源批量查询优化)
     *
     * @param ids 订单ID集合
     * @return 订单详情列表
     */
    public List<OrderGetResponse> batchGetSimpleByIds(List<String> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return Collections.emptyList();
        }
        List<Order> orders = orderMapper.selectByIds(ids);
        if (CollectionUtils.isEmpty(orders)) {
            return Collections.emptyList();
        }
        Map<String, List<BaseModuleFieldValue>> fieldValueMap = orderFieldService.getResourceFieldMap(ids, true);

        return orders.stream().map(order -> {
            OrderGetResponse response = BeanUtils.copyBean(new OrderGetResponse(), order);
            response.setModuleFields(fieldValueMap.get(order.getId()));
            return response;
        }).toList();
    }

    /**
     * 编辑订单
     */
    @OperationLog(module = LogModule.ORDER_INDEX, type = LogType.UPDATE, resourceId = "{#request.id}")
    @HitApproval(formKey = FormKey.ORDER, executeType = ExecuteTimingEnum.UPDATE, resourceId = "{#request.id}", operatorId = "{#userId}", comment = "{#request.comment}")
    public Order update(OrderUpdateRequest request, String userId, String orgId) {
        Order oldOrder = orderMapper.selectByPrimaryKey(request.getId());
        List<BaseModuleFieldValue> moduleFields = request.getModuleFields();
        ModuleFormConfigDTO moduleFormConfigDTO = request.getModuleFormConfigDTO();
        if (moduleFormConfigDTO == null) {
            throw new GenericException(Translator.get("order.form.config.required"));
        }
        ModuleFormConfigDTO saveModuleFormConfigDTO = JSON.parseObject(JSON.toJSONString(moduleFormConfigDTO),
                ModuleFormConfigDTO.class);
        Optional.ofNullable(oldOrder).ifPresentOrElse(item -> {
            List<BaseModuleFieldValue> originFields = orderFieldService
                    .getModuleFieldValuesByResourceId(request.getId());
            Order order = BeanUtils.copyBean(new Order(), request);
            order.setUpdateTime(System.currentTimeMillis());
            order.setUpdateUser(userId);
            // 保留不可更改的字段
            order.setNumber(oldOrder.getNumber());
            order.setCreateUser(oldOrder.getCreateUser());
            order.setCreateTime(oldOrder.getCreateTime());
            order.setStage(oldOrder.getStage());
            order.setApprovalStatus(oldOrder.getApprovalStatus());
            //判断总金额
            setAmount(request.getAmount(), order);
            // 统计字段: 关联字段在下面会被覆盖, 改之前先把它当前指向的宿主捕下来 ——
            // 改成别的关联对象时, 变更前那条宿主的统计值会偏大, 而改完就再也查不出它了
            StatisticHostScope statisticScope = statisticFieldService.captureRelatedHosts(
                    FormKey.ORDER.getKey(), List.of(request.getId()), orgId);
            updateFields(moduleFields, order, orgId, userId);
            orderMapper.update(order);
            // 统计字段: 改前改后关联到的宿主记录都要重算(关联没动时这两批是同一批, 去重后只算一次)
            statisticFieldService.refreshAfterRelatedChange(statisticScope, List.of(request.getId()));
            //删除快照
            LambdaQueryWrapper<OrderSnapshot> delWrapper = new LambdaQueryWrapper<>();
            delWrapper.eq(OrderSnapshot::getOrderId, request.getId());
            List<OrderSnapshot> orderSnapshots = snapshotBaseMapper.selectListByLambda(delWrapper);
            if (CollectionUtils.isNotEmpty(orderSnapshots)) {
                OrderSnapshot first = orderSnapshots.getFirst();
                if (first != null) {
                    OrderGetResponse response = JSON.parseObject(first.getOrderValue(), OrderGetResponse.class);
                    List<BaseModuleFieldValue> originModuleFields = response.getModuleFields();
                    originFields.addAll(originModuleFields);
                }
            }
            deleteBusinessSnapshots(delWrapper);
            //保存快照
            List<BaseModuleFieldValue> resolveFieldValues = moduleFormService.resolveSnapshotFields(moduleFields,
                    moduleFormConfigDTO, orderFieldService, order.getId());
            // get 方法需要使用orgId
            order.setOrganizationId(orgId);
            OrderGetResponse response = get(order, resolveFieldValues, moduleFormConfigDTO);
            saveSnapshot(order, saveModuleFormConfigDTO, response);
            // 处理日志上下文
            baseService.handleUpdateLogWithSubTable(oldOrder, order, originFields, moduleFields, request.getId(),
                    order.getName(), Translator.get("products_info"), moduleFormConfigDTO);

            // 消息通知: old 取改前实体与改前字段值, new 取改后实体与改后字段值
            List<BaseModuleFieldValue> newFields = moduleFields == null ? originFields : moduleFields;
            commonNoticeSendService.sendNoticeByConfig(NotificationConstants.Module.ORDER,
                    NotificationConstants.Event.ORDER_UPDATE, userId, orgId, true, false,
                    oldOrder, originFields, order, newFields);
        }, () -> {
            throw new GenericException(CrmHttpResultCode.NOT_FOUND);
        });
        return orderMapper.selectByPrimaryKey(request.getId());
    }

    private void setAmount(String amount, Order order) {
        if (StringUtils.isNotBlank(amount)) {
            order.setAmount(new BigDecimal(amount));
            if (order.getAmount().compareTo(MAX_AMOUNT) > 0) {
                throw new GenericException(Translator.get("order.amount.exceed.max"));
            }
        } else {
            order.setAmount(BigDecimal.ZERO);
        }
    }

    /**
     * 更新自定义字段
     */
    private void updateFields(List<BaseModuleFieldValue> moduleFields, Order order, String orgId, String userId) {
        if (moduleFields == null) {
            return;
        }
        orderFieldService.deleteByResourceId(order.getId());
        orderFieldService.saveModuleField(order, orgId, userId, moduleFields, true);
    }

    /**
     * 删除订单
     *
     * @param id 订单ID
     */
    @Override
    @OperationLog(module = LogModule.ORDER_INDEX, type = LogType.DELETE, resourceId = "{#id}")
    public void delete(String id, String userId, String orgId) {
        Order order = orderMapper.selectByPrimaryKey(id);
        if (order == null) {
            throw new GenericException(CrmHttpResultCode.NOT_FOUND);
        }

        // 删除会同时毁掉关联字段的值, 所以「这个订单关联了谁」只能删前先捕; 重算又要等删完才准。
        StatisticHostScope statisticScope = statisticFieldService.captureRelatedHosts(
                FormKey.ORDER.getKey(), List.of(id), orgId);
        orderFieldService.deleteByResourceId(id);
        orderMapper.deleteByPrimaryKey(id);
        // 清理审批待办
        approvalTodoService.deletePendingTasksByResourceIds(List.of(id));

        //删除快照
        LambdaQueryWrapper<OrderSnapshot> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(OrderSnapshot::getOrderId, id);
        deleteBusinessSnapshots(wrapper);
        // 删完再重算, 此时被删的那条已经不在, 不会被统计进去。
        statisticFieldService.refreshAfterRelatedDelete(statisticScope);
        // 添加日志上下文
        OperationLogContext.setResourceName(order.getName());

        // 消息通知
        commonNoticeSendService.sendNoticeByConfig(NotificationConstants.Module.ORDER,
                NotificationConstants.Event.ORDER_DELETE, userId, orgId, true, true,
                order, null, null, null);
    }

    @HitApproval(formKey = FormKey.ORDER, executeType = ExecuteTimingEnum.DELETE, resourceId = "{#id}", operatorId = "{#userId}")
    public void deleteWithApprovalCheck(String id, String userId, String orgId) {
        // 自调用 bypass 代理, delete 上的 @OperationLog 不会生效; 从容器取代理对象才能记上删除日志
        Objects.requireNonNull(CommonBeanFactory.getBean(OrderService.class)).delete(id, userId, orgId);
    }

    public void batchDelete(List<String> ids, String userId, String orgId) {
        List<Order> orders = orderMapper.selectByIds(ids);

        List<String> permittedIds = approvalFlowService.filterResourcesWithPermission(
                ApprovalFormTypeEnum.ORDER.getValue(),
                orders,
                PermissionConstants.ORDER_DELETE,
                orgId,
                Order::getId,
                Order::getApprovalStatus);
        if (CollectionUtils.isEmpty(permittedIds)) {
            return;
        }

        List<Order> permittedOrders = orders.stream()
                .filter(order -> permittedIds.contains(order.getId()))
                .toList();
        Map<String, String> nameMap = permittedOrders.stream()
                .collect(Collectors.toMap(Order::getId, Order::getName));

        ApprovalResourceService approvalResourceService = CommonBeanFactory.getBean(ApprovalResourceService.class);
        List<String> approvalIds = approvalResourceService.batchDeleteTriggerApproval(
                permittedIds, FormKey.ORDER, orgId, userId, nameMap);
        List<String> deleteIds = approvalIds.isEmpty()
                ? permittedIds
                : permittedIds.stream().filter(id -> !approvalIds.contains(id)).toList();
        if (CollectionUtils.isEmpty(deleteIds)) {
            return;
        }

        // 捕的是审批分流之后真正要删的 deleteIds, 不是 permittedIds —— 走审批的那批此刻并没删掉,
        // 捕了就是白捕, 而且审批通过后还会由审批侧再删一次, 那次自会重算。
        // 删除会同时毁掉关联字段的值, 所以只能删前先捕; 重算又要等删完才准。
        StatisticHostScope statisticScope = statisticFieldService.captureRelatedHosts(
                FormKey.ORDER.getKey(), deleteIds, orgId);
        orderFieldService.deleteByResourceIds(deleteIds);
        orderMapper.deleteByIds(deleteIds);
        // 清理审批待办
        approvalTodoService.deletePendingTasksByResourceIds(deleteIds);
        LambdaQueryWrapper<OrderSnapshot> wrapper = new LambdaQueryWrapper<>();
        wrapper.in(OrderSnapshot::getOrderId, deleteIds);
        deleteBusinessSnapshots(wrapper);
        // 删完再重算, 此时被删的那批已经不在, 不会被统计进去。
        statisticFieldService.refreshAfterRelatedDelete(statisticScope);

        List<LogDTO> logs = permittedOrders.stream()
                .filter(order -> deleteIds.contains(order.getId()))
                .map(order -> new LogDTO(orgId, order.getId(), userId, LogType.DELETE,
                        LogModule.ORDER_INDEX, order.getName()))
                .toList();
        logService.batchAdd(logs);

        // 消息通知: 只对真正删除的这批发送(走审批的那批此刻并未删除)
        permittedOrders.stream()
                .filter(order -> deleteIds.contains(order.getId()))
                .forEach(order -> commonNoticeSendService.sendNoticeByConfig(
                        NotificationConstants.Module.ORDER, NotificationConstants.Event.ORDER_DELETE,
                        userId, orgId, true, true, order, null, null, null));
    }

    @Override
    public FormKey getFormKey() {
        return FormKey.ORDER;
    }

    /**
     * ⚠️反射调用; 勿修改入参, 返回, 方法名!
     *
     * @param id 订单ID
     * @return 订单详情
     */
    public OrderGetResponse getSnapshot(String id, String orgId) {
        OrderGetResponse response = new OrderGetResponse();
        Order order = orderMapper.selectByPrimaryKey(id);
        if (order == null) {
            return null;
        }
        LambdaQueryWrapper<OrderSnapshot> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(OrderSnapshot::getOrderId, id);
        OrderSnapshot snapshot = snapshotBaseMapper.selectListByLambda(wrapper).stream().findFirst().orElse(null);
        if (snapshot != null) {
            response = JSON.parseObject(snapshot.getOrderValue(), OrderGetResponse.class);
            if (StringUtils.isNotBlank(order.getCustomerId())) {
                Customer customer = customerBaseMapper.selectByPrimaryKey(order.getCustomerId());
                if (customer != null) {
                    response.setInCustomerPool(customer.getInSharedPool());
                    response.setPoolId(customer.getPoolId());
                }
            }
            if (Strings.CI.equals(response.getApprovalStatus(), ApprovalStatus.APPROVING.name())) {
                Map<String, Boolean> firstNodeApproved = baseService
                        .getApprovingResourceFirstNodeApproved(List.of(response.getId()), orgId);
                response.setFirstApproved(firstNodeApproved.get(response.getId()));
                response.setSubmitterId(baseService.getApprovingResourceSubmitterId(response.getId()));
            }
        }
        response.setApproved(order.getApproved());
        return response;
    }

    /**
     * ⚠️反射调用: 由审批执行操作统一调用, 勿修改
     *
     * @param param 参数
     */
    public void updateSnapshotApprovalStatus(ResourceSnapshotApprovalParam param) {
        OrderSnapshot snapshotCriteria = new OrderSnapshot();
        snapshotCriteria.setOrderId(param.getResourceId());
        OrderSnapshot snapshot = snapshotBaseMapper.selectOne(snapshotCriteria);
        if (snapshot != null) {
            OrderGetResponse response = JSON.parseObject(snapshot.getOrderValue(), OrderGetResponse.class);
            response.setApprovalStatus(param.getApprovalStatus());
            snapshot.setOrderValue(JSON.toJSONString(response));
            snapshotBaseMapper.update(snapshot);
        }
    }

    /**
     * ⚠️反射调用: 由审批执行后置操作统一调用, 勿修改
     *
     * @param postFieldParam 参数
     */
    @SuppressWarnings({ "unchecked", "rawtypes" })
    public void updateApprovalPostField(ResourceApprovalPostUpdateParam postFieldParam) {
        ModuleFormConfigDTO formConfig = getFormConfig(OrganizationContext.getOrganizationId());
        List<BaseField> fields = formConfig.getFields();
        Map<String, BaseField> fieldConfigMap = fields.stream().collect(Collectors.toMap(BaseField::getId, f -> f));
        Order order = orderMapper.selectByPrimaryKey(postFieldParam.getResourceId());
        // 保存原始数据用于日志记录
        Order originOrder = BeanUtils.copyBean(new Order(), order);
        List<BaseModuleFieldValue> originFields = orderFieldService
                .getModuleFieldValuesByResourceId(postFieldParam.getResourceId());
        List<OrderField> orderFields = new ArrayList<>();
        List<OrderFieldBlob> orderFieldBlobs = new ArrayList<>();
        OrderSnapshot snapshotCriteria = new OrderSnapshot();
        snapshotCriteria.setOrderId(postFieldParam.getResourceId());
        OrderSnapshot snapshot = snapshotBaseMapper.selectOne(snapshotCriteria);
        OrderGetResponse response = new OrderGetResponse();
        if (snapshot != null) {
            response = JSON.parseObject(snapshot.getOrderValue(), OrderGetResponse.class);
        }

        ResourceApprovalFieldUpdateParam stageField = postFieldParam.getFields().stream()
                .filter(param -> Strings.CS.equals(param.getFieldId(), "stage") && param.getFieldValue() != null)
                .findFirst().orElse(null);
        boolean stageFlag = handleStageSetting(stageField, order, postFieldParam);

        for (ResourceApprovalFieldUpdateParam fieldUpdateParam : postFieldParam.getFields()) {
            if (Strings.CS.equals(fieldUpdateParam.getFieldId(), "stage") && fieldUpdateParam.getFieldValue() != null
                    && stageFlag) {
                orderFieldService.setResourceFieldValue(order, "stage", fieldUpdateParam.getFieldValue());
                continue;
            }
            if (!fieldConfigMap.containsKey(fieldUpdateParam.getFieldId())
                    || fieldUpdateParam.getFieldValue() == null) {
                continue;
            }
            BaseField fieldConfig = fieldConfigMap.get(fieldUpdateParam.getFieldId());
            AbstractModuleFieldResolver customFieldResolver = ModuleFieldResolverFactory
                    .getResolver(fieldConfig.getType());
            if (fieldConfig.hasBusinessKey()) {
                // 业务主表字段
                orderFieldService.setResourceFieldValue(order, fieldConfig.getBusinessKey(),
                        fieldUpdateParam.getFieldValue());
            } else {
                // 自定义字段
                Optional<BaseModuleFieldValue> findField = response.getModuleFields().stream()
                        .filter(fieldValue -> Strings.CI.equals(fieldValue.getFieldId(), fieldUpdateParam.getFieldId()))
                        .findAny();
                if (findField.isPresent()) {
                    findField.get().setFieldValue(fieldUpdateParam.getFieldValue());
                } else {
                    BaseModuleFieldValue fv = new BaseModuleFieldValue();
                    fv.setFieldId(fieldUpdateParam.getFieldId());
                    fv.setFieldValue(fieldUpdateParam.getFieldValue());
                    response.getModuleFields().add(fv);
                }
                if (fieldConfig.isBlob()) {
                    // 自定义大表
                    orderFieldService.getResourceFieldBlobMapper()
                            .deleteByLambda(new LambdaQueryWrapper<OrderFieldBlob>()
                                    .eq(OrderFieldBlob::getFieldId, fieldUpdateParam.getFieldId())
                                    .eq(OrderFieldBlob::getResourceId, postFieldParam.getResourceId()));
                    OrderFieldBlob field = new OrderFieldBlob();
                    field.setId(IDGenerator.nextStr());
                    field.setResourceId(postFieldParam.getResourceId());
                    field.setFieldId(fieldUpdateParam.getFieldId());
                    field.setFieldValue(
                            customFieldResolver.convertToString(fieldConfig, fieldUpdateParam.getFieldValue()));
                    orderFieldBlobs.add(field);
                } else {
                    // 自定义表
                    orderFieldService.getResourceFieldMapper().deleteByLambda(new LambdaQueryWrapper<OrderField>()
                            .eq(OrderField::getFieldId, fieldUpdateParam.getFieldId())
                            .eq(OrderField::getResourceId, postFieldParam.getResourceId()));
                    OrderField field = new OrderField();
                    field.setId(IDGenerator.nextStr());
                    field.setResourceId(postFieldParam.getResourceId());
                    field.setFieldId(fieldUpdateParam.getFieldId());
                    field.setFieldValue(
                            customFieldResolver.convertToString(fieldConfig, fieldUpdateParam.getFieldValue()));
                    orderFields.add(field);
                }
            }
        }
        orderMapper.updateById(order);
        if (CollectionUtils.isNotEmpty(orderFields)) {
            orderFieldService.getResourceFieldMapper().batchInsert(orderFields);
        }
        if (CollectionUtils.isNotEmpty(orderFieldBlobs)) {
            orderFieldService.getResourceFieldBlobMapper().batchInsert(orderFieldBlobs);
        }
        // 更新快照
        if (snapshot != null) {
            OrderGetResponse snapshotRes = get(order, response.getModuleFields(), formConfig);
            snapshot.setOrderValue(JSON.toJSONString(snapshotRes));
            snapshotBaseMapper.update(snapshot);
            syncBusinessSnapshot(OrganizationContext.getOrganizationId(), snapshot);
        }
        // 记录审批后置字段更新日志
        baseService.handleUpdateLogWithSubTable(originOrder, order, originFields,
                orderFieldService.getModuleFieldValuesByResourceId(postFieldParam.getResourceId()),
                postFieldParam.getResourceId(), order.getName(), Translator.get("products_info"), formConfig);
        // 从 OperationLogContext 中获取日志信息并手动记录
        LogContextInfo contextInfo = OperationLogContext.getContext();
        if (contextInfo != null) {
            String orgId = OrganizationContext.getOrganizationId();
            LogDTO logDTO = new LogDTO(orgId, postFieldParam.getResourceId(), postFieldParam.getOperator(),
                    LogType.UPDATE, LogModule.ORDER_INDEX, order.getName());
            logDTO.setOriginalValue(contextInfo.getOriginalValue());
            logDTO.setModifiedValue(contextInfo.getModifiedValue());
            logService.add(logDTO);
            OperationLogContext.clear();
        }
    }

    /**
     * 审批后置操作更新阶段配置
     */
    private boolean handleStageSetting(ResourceApprovalFieldUpdateParam stageField, Order originOrder,
            ResourceApprovalPostUpdateParam postFieldParam) {
        if (stageField == null) {
            return true;
        }
        try {
            if (!stageAdvancedConfigService.checkStage(originOrder.getStage(), stageField.getFieldValue().toString(),
                    FormKey.ORDER.getKey())) {
                return true;
            }
        } catch (Exception e) {
            return false;
        }
        StageConfigResponse first = extOrderStageConfigMapper.getStageConfigList(originOrder.getOrganizationId())
                .getFirst();
        if (Strings.CI.equals(first.getCirculationType(), CirculationTypeEnum.ADVANCED.name())) {
            StageAdvancedConfig config = extStageAdvancedConfigMapper.getConfigByOriginAndTarget(originOrder.getStage(),
                    stageField.getFieldValue().toString(), FormKey.ORDER.name());
            if (config == null || config.getFieldConfig() == null) {
                return true;
            }
            List<CirculationFieldValue> circulationFieldValues = JSON.parseObject(config.getFieldConfig(),
                    new TypeReference<>() {
                    });
            List<ResourceApprovalFieldUpdateParam> fields = new ArrayList<>();
            circulationFieldValues.forEach(field -> {
                if (Strings.CI.equals(field.getValueType(), CirculationFieldValueTypeEnum.FIXED_VALUE.name())) {
                    if (field.getFieldValue() != null) {
                        ResourceApprovalFieldUpdateParam param = new ResourceApprovalFieldUpdateParam();
                        param.setEnable(true);
                        param.setFieldId(field.getFieldId());
                        param.setFieldValue(field.getFieldValue());
                        fields.add(param);
                    }
                }
            });
            List<ResourceApprovalFieldUpdateParam> newFields = Optional.ofNullable(postFieldParam.getFields())
                    .map(ArrayList::new)
                    .orElseGet(ArrayList::new);
            newFields.addAll(fields);
            postFieldParam.setFields(newFields);
        }
        return true;
    }

    /**
     * 订单列表
     */
    public PagerWithOption<List<OrderListResponse>> list(OrderPageRequest request, String userId, String orgId,
            DeptDataPermissionDTO deptDataPermission, Boolean source) {
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        List<OrderListResponse> list = extOrderMapper.list(request, orgId, userId, deptDataPermission, source);
        List<OrderListResponse> results = buildList(list, orgId);
        ModuleFormConfigDTO customerFormConfig = getFormConfig(orgId);
        Map<String, List<OptionDTO>> optionMap = buildOptionMap(list, results, customerFormConfig);

        return PageUtils.setPageInfoWithOption(page, results, optionMap);
    }

    private Map<String, List<OptionDTO>> buildOptionMap(List<OrderListResponse> list, List<OrderListResponse> buildList,
            ModuleFormConfigDTO formConfig) {
        // 获取所有模块字段的值
        List<BaseModuleFieldValue> moduleFieldValues = moduleFormService.getBaseModuleFieldValues(list,
                OrderListResponse::getModuleFields);
        // 获取选项值对应的 option
        Map<String, List<OptionDTO>> optionMap = moduleFormService.getOptionMap(formConfig, moduleFieldValues);
        // 补充负责人选项
        List<OptionDTO> ownerFieldOption = moduleFormService.getBusinessFieldOption(buildList,
                OrderListResponse::getOwner, OrderListResponse::getOwnerName);
        optionMap.put(BusinessModuleField.ORDER_OWNER.getBusinessKey(), ownerFieldOption);
        return optionMap;
    }

    private ModuleFormConfigDTO getFormConfig(String orgId) {
        return moduleFormCacheService.getBusinessFormConfig(FormKey.ORDER.getKey(), orgId);
    }

    public List<OrderListResponse> buildList(List<OrderListResponse> list, String orgId) {
        if (CollectionUtils.isEmpty(list)) {
            return list;
        }

        List<String> orderIds = list.stream().map(OrderListResponse::getId)
                .collect(Collectors.toList());
        Map<String, List<BaseModuleFieldValue>> orderFiledMap = orderFieldService.getResourceFieldMap(orderIds, true);
        Map<String, List<BaseModuleFieldValue>> resolvefieldValueMap = orderFieldService.setBusinessRefFieldValue(list,
                moduleFormService.getFlattenFormFields(FormKey.ORDER.getKey(), orgId), orderFiledMap);

        List<String> ownerIds = list.stream()
                .map(OrderListResponse::getOwner)
                .distinct()
                .toList();
        Map<String, UserDeptDTO> userDeptMap = baseService.getUserDeptMapByUserIds(ownerIds, orgId);

        Map<String, String> stageNameMap = extOrderStageConfigMapper.getStageConfigList(orgId).stream()
                .collect(Collectors.toMap(StageConfigResponse::getId,
                        StageConfigResponse::getName));

        List<String> approvingResourceIds = list.stream()
                .filter(item -> Strings.CI.contains(item.getApprovalStatus(), ApprovalStatus.APPROVING.name()))
                .map(OrderListResponse::getId).toList();
        Map<String, Boolean> firstNodeApprovedMap = baseService
                .getApprovingResourceFirstNodeApproved(approvingResourceIds, orgId);
        // 提审人仅存在于审批中的订单, 非审批中状态无需查询审批实例, 统一返回空
        Map<String, String> submitterIdMap = baseService.getApprovingResourceSubmitterIds(approvingResourceIds);

        list.forEach(item -> {
            UserDeptDTO userDeptDTO = userDeptMap.get(item.getOwner());
            if (userDeptDTO != null) {
                item.setDepartmentId(userDeptDTO.getDeptId());
                item.setDepartmentName(userDeptDTO.getDeptName());
            }
            item.setStageName(stageNameMap.get(item.getStage()));
            // 获取自定义字段
            List<BaseModuleFieldValue> orderFields = resolvefieldValueMap.get(item.getId());
            item.setModuleFields(orderFields);
            item.setFirstApproved(firstNodeApprovedMap.get(item.getId()));
            item.setSubmitterId(submitterIdMap.get(item.getId()));
        });
        return baseService.setCreateUpdateOwnerUserName(list);
    }

    /**
     * 获取表单快照
     */
    public ModuleFormConfigDTO getFormSnapshot(String id, String orgId) {
        Order order = orderMapper.selectByPrimaryKey(id);
        if (order == null) {
            throw new GenericException(CrmHttpResultCode.NOT_FOUND);
        }
        LambdaQueryWrapper<OrderSnapshot> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(OrderSnapshot::getOrderId, id);
        OrderSnapshot snapshot = snapshotBaseMapper.selectListByLambda(wrapper).stream().findFirst().orElse(null);
        if (snapshot != null) {
            return JSON.parseObject(snapshot.getOrderProp(), ModuleFormConfigDTO.class);
        } else {
            return moduleFormCacheService.getBusinessFormConfig(FormKey.ORDER.getKey(), orgId);
        }
    }

    public ResourceTabEnableDTO getTabEnableConfig(String userId, String orgId) {
        List<RolePermissionDTO> rolePermissions = permissionCache.getRolePermissions(userId, orgId);
        return PermissionUtils.getTabEnableConfig(userId, PermissionConstants.ORDER_READ, rolePermissions);
    }

    private void updateStageSnapshot(String id, String stage) {
        if (StringUtils.isBlank(stage)) {
            return;
        }
        LambdaQueryWrapper<OrderSnapshot> delWrapper = new LambdaQueryWrapper<>();
        delWrapper.eq(OrderSnapshot::getOrderId, id);
        List<OrderSnapshot> orderSnapshots = snapshotBaseMapper.selectListByLambda(delWrapper);
        OrderSnapshot first = orderSnapshots.getFirst();
        if (first != null) {
            OrderGetResponse response = JSON.parseObject(first.getOrderValue(), OrderGetResponse.class);
            response.setStage(stage);
            first.setOrderValue(JSON.toJSONString(response));
            snapshotBaseMapper.update(first);
        }
    }

    public Order selectByPrimaryKey(String id) {
        return orderMapper.selectByPrimaryKey(id);
    }

    @OperationLog(module = LogModule.ORDER_INDEX, type = LogType.UPDATE, resourceId = "{#request.id}")
    @HitApproval(formKey = FormKey.ORDER, executeType = ExecuteTimingEnum.UPDATE, resourceId = "{#request.id}", operatorId = "{#userId}", comment = "{#request.comment}")
    public void updateStage(OrderStageRequest request, String userId, String orgId) {
        Order oldOrder = orderMapper.selectByPrimaryKey(request.getId());
        if (oldOrder == null) {
            throw new GenericException(CrmHttpResultCode.NOT_FOUND);
        }

        if (!stageAdvancedConfigService.checkStage(oldOrder.getStage(), request.getStage(), FormKey.ORDER.getKey())) {
            return;
        }
        List<BaseModuleFieldValue> originCustomerFields = orderFieldService
                .getModuleFieldValuesByResourceId(request.getId());

        Order newOrder = BeanUtils.copyBean(new Order(), oldOrder);
        newOrder.setStage(request.getStage());
        newOrder.setUpdateUser(userId);
        newOrder.setUpdateTime(System.currentTimeMillis());
        orderMapper.update(newOrder);

        updateFieldAndSnapshot(newOrder, request.getFields(), userId);

        Order order = orderMapper.selectByPrimaryKey(request.getId());
        List<BaseModuleFieldValue> newFields = orderFieldService.getModuleFieldValuesByResourceId(request.getId());
        baseService.handleUpdateLogWithSubTable(oldOrder, order, originCustomerFields,
                newFields,
                request.getId(), order.getName(), Translator.get("products_info"), getFormConfig(orgId));

        // 消息通知: 阶段变更按编辑订单发送, old 取改前实体, new 取改后实体
        Map<String, Object> stageNameMap = extOrderStageConfigMapper.getStageConfigList(orgId).stream()
                .collect(Collectors.toMap(StageConfigResponse::getId, StageConfigResponse::getName));
        Map<String, Object> oldValues = new HashMap<>(3);
        oldValues.put("stage", oldOrder.getStage());
        oldValues.put("name", order.getName());
        oldValues.put("owner", order.getOwner());

        Map<String, Object> newValue = new HashMap<>(3);
        newValue.put("stage", order.getStage());
        newValue.put("name", order.getName());
        newValue.put("owner", order.getOwner());

        commonNoticeSendService.sendNoticeByConfig(NoticeSendContext.builder()
                .taskType(NotificationConstants.Module.ORDER)
                .action(NotificationConstants.Event.ORDER_UPDATE)
                .operatorId(userId)
                .organizationId(orgId)
                .resourceId(order.getId())
                .resourceName(order.getName())
                .paramMap(Map.of("fieldId", Translator.get("log.orderStage"), "fieldValue",
                        stageNameMap.getOrDefault(request.getStage(), request.getStage())))
                .oldValues(oldValues)
                .newValues(newValue)
                .excludeSelf(true)
                .eventOnly(false)
                .build());


    }

    private void updateFieldAndSnapshot(Order order, List<BaseModuleFieldValue> requestFields, String userId) {
        if (CollectionUtils.isNotEmpty(requestFields)) {
            ModuleFormConfigDTO businessFormConfig = moduleFormCacheService
                    .getBusinessFormConfig(FormKey.ORDER.getKey(), order.getOrganizationId());
            List<BaseField> fields = businessFormConfig.getFields();
            requestFields.forEach(field -> {
                BaseField baseField = fields.stream()
                        .filter(customField -> customField.getId().equals(field.getFieldId())).findFirst().orElse(null);
                ResourceBatchEditRequest updateRequest = new ResourceBatchEditRequest();
                updateRequest.setIds(List.of(order.getId()));
                updateRequest.setFieldId(field.getFieldId());
                updateRequest.setFieldValue(field.getFieldValue());
                orderFieldService.batchUpdate(updateRequest, baseField, List.of(order), Order.class,
                        LogModule.ORDER_INDEX, extOrderMapper::batchUpdate, userId, order.getOrganizationId(), false);

                // 处理附件类型字段: 转存新增的临时附件, 移除已删除的正式附件
                Map<String, BaseModuleFieldValue> fieldValueMap = requestFields.stream()
                        .collect(Collectors.toMap(BaseModuleFieldValue::getFieldId, Function.identity(),
                                (v1, v2) -> v2));
                orderFieldService.processAttachmentFields(order.getOrganizationId(), order.getId(), userId, fields,
                        fieldValueMap);
            });
        }
        OrderSnapshot snapshotCriteria = new OrderSnapshot();
        snapshotCriteria.setOrderId(order.getId());
        OrderSnapshot snapshot = snapshotBaseMapper.selectOne(snapshotCriteria);
        if (snapshot != null) {
            ModuleFormConfigDTO orderFormConfig = getFormConfig(order.getOrganizationId());
            List<BaseModuleFieldValue> orderFields = orderFieldService.getModuleFieldValuesByResourceId(order.getId());
            Order newOrder = orderMapper.selectByPrimaryKey(order.getId());
            OrderGetResponse snapshotRes = get(newOrder, orderFields, orderFormConfig);
            snapshot.setOrderValue(JSON.toJSONString(snapshotRes));
            snapshotBaseMapper.update(snapshot);
            syncBusinessSnapshot(OrganizationContext.getOrganizationId(), snapshot);
        }
    }

    /**
     * 批量更新订单
     *
     * @param request 批量编辑参数
     * @param userId  当前用户ID
     * @param orgId   当前组织ID
     */
    public BatchAffectReasonResponse batchUpdate(ResourceBatchEditRequest request, String userId, String orgId) {
        BaseField field = orderFieldService.getAndCheckField(request.getFieldId(), orgId);
        moduleFormService.setFieldBusinessParam(field);
        List<Order> originOrders = orderMapper.selectByIds(request.getIds());
        if (CollectionUtils.isEmpty(originOrders)) {
            return BatchAffectReasonResponse.builder().success(0).fail(0).skip(0)
                    .errorMessages(Translator.get("order_not_exist")).build();
        }

        // 校验状态权限，过滤出有权限操作的订单
        List<String> permittedIds = approvalFlowService.filterResourcesWithPermission(
                ApprovalFormTypeEnum.ORDER.getValue(),
                originOrders,
                PermissionConstants.ORDER_UPDATE,
                orgId,
                Order::getId,
                Order::getApprovalStatus);

        if (CollectionUtils.isEmpty(permittedIds)) {
            return BatchAffectReasonResponse.builder().success(0).fail(originOrders.size()).skip(0)
                    .errorMessages(Translator.get("no.operation.permission")).build();
        }
        ApprovalResourceService approvalResourceService = CommonBeanFactory.getBean(ApprovalResourceService.class);
        approvalResourceService.batchEditTriggerApproval(permittedIds, request.getFieldId(), FormKey.ORDER, orgId,
                userId, field.getName(), request.getFieldValue());

        List<Order> permittedOrders = originOrders.stream()
                .filter(o -> permittedIds.contains(o.getId()))
                .collect(Collectors.toList());

        ResourceBatchEditRequest filteredRequest = new ResourceBatchEditRequest();
        filteredRequest.setIds(permittedIds);
        filteredRequest.setFieldId(request.getFieldId());
        filteredRequest.setFieldValue(request.getFieldValue());

        // 统计字段: 批量编辑只改一个字段, 改的若是关联字段, 下面这批订单的关联关系会整批换人 ——
        // 换之前它们指向的宿主得先捕下来, 否则那些宿主的统计值会一直偏大; 改的不是关联字段时
        // 这一步在服务内部直接短路, 只多一次反查。用 permittedIds: 没权限的那些根本没被写
        StatisticHostScope statisticScope = statisticFieldService.captureRelatedHostsForFieldChange(
                FormKey.ORDER.getKey(), request.getFieldId(), permittedIds, orgId);
        // 通知需要改前改后的字段值: 自定义字段在下面会被整批覆盖, 先把改前的值取出来
        Map<String, List<BaseModuleFieldValue>> originFieldMap = orderFieldService
                .getResourceFieldMap(permittedIds, true);
        orderFieldService.batchUpdate(filteredRequest, field, permittedOrders, Order.class, LogModule.ORDER_INDEX,
                extOrderMapper::batchUpdate, userId, orgId, true);
        // 统计字段: 改前改后关联到的宿主记录都要重算(关联没动时这两批是同一批, 去重后只算一次)
        statisticFieldService.refreshAfterRelatedChange(statisticScope, permittedIds);

        ModuleFormConfigDTO moduleFormConfigDTO = getFormConfig(orgId);
        ModuleFormConfigDTO saveModuleFormConfigDTO = JSON.parseObject(JSON.toJSONString(moduleFormConfigDTO),
                ModuleFormConfigDTO.class);

        LambdaQueryWrapper<OrderSnapshot> delWrapper = new LambdaQueryWrapper<>();
        delWrapper.in(OrderSnapshot::getOrderId, permittedIds);
        deleteBusinessSnapshots(delWrapper);

        List<Order> latestOrders = orderMapper.selectByIds(permittedIds);
        Map<String, Order> latestOrderMap = latestOrders.stream().collect(Collectors.toMap(Order::getId, item -> item));
        Map<String, List<BaseModuleFieldValue>> fieldMap = orderFieldService.getResourceFieldMap(permittedIds, true);

        List<OrderSnapshot> snapshots = new ArrayList<>();
        for (String id : permittedIds) {
            Order order = latestOrderMap.get(id);
            if (order == null) {
                continue;
            }
            List<BaseModuleFieldValue> orderFields = fieldMap.getOrDefault(id, new ArrayList<>());
            List<BaseModuleFieldValue> resolveFieldValues = moduleFormService.resolveSnapshotFields(orderFields,
                    moduleFormConfigDTO, orderFieldService, id);
            OrderGetResponse response = get(order, resolveFieldValues, moduleFormConfigDTO);
            if (CollectionUtils.isNotEmpty(response.getModuleFields())) {
                response.setModuleFields(response.getModuleFields().stream()
                        .filter(f -> f.getFieldValue() != null
                                && StringUtils.isNotBlank(f.getFieldValue().toString())
                                && !"[]".equals(f.getFieldValue().toString()))
                        .toList());
            }
            OrderSnapshot snapshot = new OrderSnapshot();
            snapshot.setId(IDGenerator.nextStr());
            snapshot.setOrderId(id);
            snapshot.setOrderProp(JSON.toJSONString(saveModuleFormConfigDTO));
            snapshot.setOrderValue(JSON.toJSONString(response));
            snapshots.add(snapshot);
        }
        if (CollectionUtils.isNotEmpty(snapshots)) {
            snapshotBaseMapper.batchInsert(snapshots);
            snapshots.forEach(snapshot -> syncBusinessSnapshot(orgId, snapshot));
        }

        // 消息通知: old 取改前实体与改前字段值, new 取改后实体与改后字段值
        Map<String, Order> originOrderMap = originOrders.stream()
                .collect(Collectors.toMap(Order::getId, item -> item));
        permittedIds.forEach(id -> {
            Order oldOrder = originOrderMap.get(id);
            Order newOrder = latestOrderMap.get(id);
            if (oldOrder == null || newOrder == null) {
                return;
            }
            commonNoticeSendService.sendNoticeByConfig(NotificationConstants.Module.ORDER,
                    NotificationConstants.Event.ORDER_UPDATE, userId, orgId, true, false,
                    oldOrder, originFieldMap.get(id), newOrder, fieldMap.get(id));
        });

        return BatchAffectReasonResponse.builder().success(permittedIds.size())
                .fail(originOrders.size() - permittedIds.size()).skip(0)
                .errorMessages(Translator.get("batch.update.reason")).build();
    }

    public void download(String id, String userId, String organizationId) {
        OrderGetResponse getResponse = get(id, organizationId);
        if (getResponse == null) {
            throw new GenericException(Translator.get("order_not_exist"));
        }

        LogDTO logDTO = new LogDTO(organizationId, id, userId, LogType.DOWNLOAD, LogModule.ORDER_INDEX,
                getResponse.getName());
        logDTO.setOriginalValue(getResponse.getName());
        logService.add(logDTO);
    }

    /**
     * 统计
     */
    public OrderStatisticResponse searchStatistic(BaseCondition request, String userId, String orgId,
            DeptDataPermissionDTO deptDataPermission) {
        if (request instanceof ListStatisticRequest statistic
                && CollectionUtils.isNotEmpty(statistic.getAggregateFields())) {
            return listStatisticService.aggregate(FormKey.ORDER, statistic, userId, orgId,
                    deptDataPermission, extOrderMapper, new OrderStatisticResponse());
        }
        OrderStatisticResponse response = extOrderMapper.searchStatistic(request, orgId, userId, deptDataPermission);
        return Optional.ofNullable(response).orElse(new OrderStatisticResponse());
    }

    /**
     * 通过ID集合获取订单名称
     *
     * @param ids id集合
     * @return 工商表头名称
     */
    public Object getOrderNameByIds(List<String> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return StringUtils.EMPTY;
        }
        List<Order> records = orderMapper.selectByIds(ids);
        if (CollectionUtils.isNotEmpty(records)) {
            List<String> names = records.stream().map(Order::getName).toList();
            return String.join(",", names);
        }
        return StringUtils.EMPTY;
    }

    /**
     * 通过名称获取订单集合
     *
     * @param names 名称
     * @return 订单名称
     */
    public List<Order> getOrderListByNames(List<String> names) {
        LambdaQueryWrapper<Order> lambdaQueryWrapper = new LambdaQueryWrapper<>();
        lambdaQueryWrapper.in(Order::getName, names);
        return orderMapper.selectListByLambda(lambdaQueryWrapper);
    }

    public Object getOrderName(String id) {
        Order order = orderMapper.selectByPrimaryKey(id);
        if (order != null) {
            return order.getName();
        }
        return null;
    }

    /**
     * 阶段看板排序
     * <p>
     * 阶段未变化时只是同列排序, 不触发审批; 跨列换阶段属于业务阶段变更, 走编辑审批流。
     */
    public void sort(StageSortRequest request, String userId) {
        //拖拽节点
        Order order = orderMapper.selectByPrimaryKey(request.getDragNodeId());
        if (order == null) {
            throw new GenericException(Translator.get("order_not_exist"));
        }
        if (Strings.CI.equals(order.getStage(), request.getStage())) {
            doSort(request, order, userId);
            return;
        }
        // 自调用不走代理, 需从容器取代理对象才能命中审批切面
        Objects.requireNonNull(CommonBeanFactory.getBean(OrderService.class)).sortWithApproval(request, userId);
    }

    /**
     * 跨列换阶段的看板排序: 阶段变更需命中编辑审批流, 排序本身照常写入
     */
    @OperationLog(module = LogModule.ORDER_INDEX, type = LogType.UPDATE, resourceId = "{#request.dragNodeId}")
    @HitApproval(formKey = FormKey.ORDER, executeType = ExecuteTimingEnum.UPDATE, resourceId = "{#request.dragNodeId}", operatorId = "{#userId}")
    public void sortWithApproval(StageSortRequest request, String userId) {
        Order order = orderMapper.selectByPrimaryKey(request.getDragNodeId());
        if (order == null) {
            throw new GenericException(Translator.get("order_not_exist"));
        }
        final Map<String, String> stageMap = extOrderStageConfigMapper.getStageConfigList(order.getOrganizationId())
                .stream()
                .collect(Collectors.toMap(StageConfigResponse::getId, StageConfigResponse::getName));
        final Map<String, String> originalVal = new HashMap<>(1);
        originalVal.put("orderStage", stageMap.get(order.getStage()));

        doSort(request, order, userId);

        // 阶段变更记录: 审批实例按变更字段匹配节点条件时依赖此处写入的日志上下文
        final Map<String, String> modifiedVal = new HashMap<>(1);
        modifiedVal.put("orderStage", stageMap.get(request.getStage()));

        OperationLogContext.setContext(
                LogContextInfo.builder()
                        .resourceName(order.getName())
                        .originalValue(originalVal)
                        .modifiedValue(modifiedVal)
                        .build());
    }

    private void doSort(StageSortRequest request, Order order, String userId) {
        Long pos = DEFAULT_POS;
        if (StringUtils.isNotBlank(request.getDropNodeId())) {
            //放入节点
            Order dropNode = orderMapper.selectByPrimaryKey(request.getDropNodeId());
            pos = dropNode.getPos();
            if (request.getDropPosition() == -1) {
                extOrderMapper.moveUpStageOrder(pos, request.getStage(), DEFAULT_POS);
                pos = pos + 1;
            } else {
                extOrderMapper.moveDownStageOrder(pos, request.getStage(), DEFAULT_POS);
            }
        }

        if (!stageAdvancedConfigService.checkStage(order.getStage(), request.getStage(), FormKey.ORDER.getKey())) {
            return;
        }

        order.setPos(pos);
        order.setStage(request.getStage());
        orderMapper.updateById(order);
        updateFieldAndSnapshot(order, request.getFields(), userId);
    }

    /**
     * 处理旧版本审批状态 (APPROVING => NONE)
     */
    public void handleOldApprovalData() {
        List<Order> orders = orderMapper.selectListByLambda(
                new LambdaQueryWrapper<Order>().eq(Order::getApprovalStatus, ApprovalStatus.APPROVING.name()));
        orders.forEach(order -> {
            ResourceSnapshotApprovalParam param = ResourceSnapshotApprovalParam
                    .builder()
                    .resourceId(order.getId())
                    .approvalStatus(ApprovalStatus.NONE.name())
                    .build();
            updateSnapshotApprovalStatus(param);
        });
        extOrderMapper.updateOldApprovalStatusNone();
    }

    @Override
    public String getPreUpdateSnapshotData(String resourceId, String userId, String orgId) {
        Order order = orderMapper.selectByPrimaryKey(resourceId);
        if (order == null) {
            return null;
        }
        List<BaseModuleFieldValue> orderFields = orderFieldService.getModuleFieldValuesByResourceId(resourceId);
        OrderApprovalSnapshotRequest snapshotReq = BeanUtils.copyBean(new OrderApprovalSnapshotRequest(), order);
        snapshotReq.setAmount(order.getAmount() != null ? order.getAmount().toString() : null);
        ModuleFormConfigDTO orderFormConfig = getFormConfig(order.getOrganizationId());
        snapshotReq.setModuleFormConfigDTO(orderFormConfig);
        moduleFormService.processBusinessFieldValues(snapshotReq, orderFields, orderFormConfig);
        return JSON.toJSONString(snapshotReq);
    }

    @Override
    public void revertToSnapshot(String resourceId, String userId, String orgId, String snapshotData) {
        try {
            OrderApprovalSnapshotRequest request = JSON.parseObject(snapshotData, OrderApprovalSnapshotRequest.class);
            if (request == null) {
                return;
            }
            HitApprovalAspect.executeSnapshotRevert(() ->
                    Objects.requireNonNull(CommonBeanFactory.getBean(OrderService.class)).update(request, userId, orgId));
            // 阶段变更不走编辑接口, 需按快照单独回退
            revertStage(request, userId);
        } catch (Exception e) {
            log.error("审批回退还原业务数据失败, resourceId:{}", resourceId, e);
        }
    }

    /**
     * 回退阶段变更
     * <p>
     * 阶段不在编辑请求的可变更字段内, 编辑回退不会带上阶段, 故按编辑前快照单独还原。
     *
     * @param request 编辑前快照
     * @param userId  用户ID
     */
    private void revertStage(OrderApprovalSnapshotRequest request, String userId) {
        if (request == null || StringUtils.isBlank(request.getStage())) {
            return;
        }
        Order current = orderMapper.selectByPrimaryKey(request.getId());
        if (current == null || Strings.CI.equals(current.getStage(), request.getStage())) {
            return;
        }
        extOrderMapper.revertStageByApproval(request.getId(), request.getStage(), userId, System.currentTimeMillis());
        // 编辑回退时刷新的业务快照里还带着变更后的阶段, 按回退后的数据再刷一次
        updateFieldAndSnapshot(current, List.of(), userId);
    }

    /**
     * 下载导入模板
     */
    public void downloadImportTpl(HttpServletResponse response, String currentOrg) {
        new EasyExcelExporter()
                .exportMultiSheetTplWithSharedHandler(response,
                        EasyExcelExporter.processDuplicateLastLevelHeads(
                                moduleFormService.getCustomImportHeadsNoRef(FormKey.ORDER.getKey(), currentOrg)),
                        Translator.get("order.import_tpl.name"), Translator.get(SheetKey.DATA),
                        Translator.get(SheetKey.COMMENT),
                        new CustomTemplateWriteHandler(
                                moduleFormService.getAllCustomImportFields(FormKey.ORDER.getKey(), currentOrg)),
                        new CustomHeadColWidthStyleStrategy());
    }

    /**
     * 导入检查
     */
    public ImportResponse importPreCheck(MultipartFile file, String importType, String currentOrg) {
        if (file == null) {
            throw new GenericException(Translator.get("file_cannot_be_null"));
        }
        return checkImportExcel(file, importType, currentOrg);
    }

    private ImportResponse checkImportExcel(MultipartFile file, String importType, String currentOrg) {
        try {
            List<BaseField> fields = moduleFormService.getAllCustomImportFields(FormKey.ORDER.getKey(), currentOrg);

            boolean supportSubHead = moduleFormService.supportSubHead(fields);
            int headRowNumber = supportSubHead ? 2 : 1;
            // 1 先读取合并单元格信息
            CustomFieldMergeCellEventListener mergeCellEventListener = new CustomFieldMergeCellEventListener();
            FastExcelFactory.read(file.getInputStream(), mergeCellEventListener)
                    .extraRead(CellExtraTypeEnum.MERGE)
                    .headRowNumber(headRowNumber)
                    .ignoreEmptyRow(true)
                    .sheet()
                    .doRead();
            // 2 校验数据
            CustomFieldCheckEventListener eventListener = new CustomFieldCheckEventListener(fields, "sales_order",
                    "sales_order_field", currentOrg,
                    mergeCellEventListener.getMergeCellMap(), mergeCellEventListener.getMergeRowDataMap(), importType);
            FastExcelFactory.read(file.getInputStream(), eventListener).headRowNumber(headRowNumber)
                    .ignoreEmptyRow(true).sheet().doRead();
            return ImportResponse.builder().errorMessages(eventListener.getErrList())
                    .successCount(eventListener.getSuccess()).failCount(eventListener.getErrList().size()).build();
        } catch (Exception e) {
            log.error("order import pre-check error: {}", e.getMessage());
            throw new GenericException(e.getMessage());
        }
    }

    /**
     * 订单导入
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ImportResponse realImport(MultipartFile file, ImportRequest request, String currentOrg, String currentUser) {
        try {
            List<BaseField> fields = moduleFormService.getAllFields(FormKey.ORDER.getKey(), currentOrg);
            boolean supportSubHead = moduleFormService.supportSubHead(fields);
            int headRowNumber = supportSubHead ? 2 : 1;

            // 1 读取合并单元格信息
            CustomFieldMergeCellEventListener mergeCellEventListener = new CustomFieldMergeCellEventListener();

            FastExcelFactory.read(file.getInputStream(), mergeCellEventListener)
                    .extraRead(CellExtraTypeEnum.MERGE)
                    .headRowNumber(headRowNumber)
                    .ignoreEmptyRow(true)
                    .sheet()
                    .doRead();

            ModuleFormConfigDTO moduleFormConfigDTO = moduleFormCacheService
                    .getBusinessFormConfig(FormKey.ORDER.getKey(), currentOrg);
            ModuleFormConfigDTO saveModuleFormConfigDTO = JSON.parseObject(JSON.toJSONString(moduleFormConfigDTO),
                    ModuleFormConfigDTO.class);
            List<StageConfigResponse> stageConfigList = extOrderStageConfigMapper.getStageConfigList(currentOrg);
            long nextPos = getNextPos(currentOrg, stageConfigList.getFirst().getId());
            CustomImportAfterDoConsumer<Order, BaseResourceSubField> afterDo = (orders, orderFields,
                    orderFieldBlobs) -> {
                var logs = new ArrayList<LogDTO>();
                ImportType importType = EnumUtils.valueOf(ImportType.class, request.getImportType());
                switch (importType) {
                case ADD -> {
                    String initialApprovalStatus = approvalFlowService.getInitialApprovalStatus(FormKey.ORDER.getKey(),
                            currentOrg);
                    Optional<BaseField> serialOptional = fields.stream().filter(
                            field -> Strings.CI.equals(field.getInternalKey(), BusinessModuleField.ORDER_NO.getKey()))
                            .findAny();
                    // 获取当前表单中计算类型字段公式包含serialOptional流水号的所有字段（排除显示字段中的计算类型字段）
                    List<BaseField> formulaFields = serialOptional
                            .map(serial -> serialNumberFormulaService.serialNumberFormulaFields(fields, serial))
                            .orElseGet(List::of);
                    for (int i = 0; i < orders.size(); i++) {
                        Order order = orders.get(i);
                        if (serialOptional.isPresent()) {
                            List<String> serialNumberRules = ((SerialNumberField) serialOptional.get())
                                    .getSerialNumberRules();
                            String serialNo = serialNumGenerator.generateByRules(serialNumberRules, currentOrg,
                                    FormKey.ORDER.getKey());
                            order.setNumber(serialNo);
                            // 根据获取到的计算字段，进行占位符替换，比如serialOptional流水号字段的name是订单编号 如果计算字段包含 ${订单编号} 则获取到的serialNo替换掉占位符，然后set到order的对应计算字段中
                            serialNumberFormulaService.fillSerialNumberFormulas(order, serialOptional.get(),
                                    formulaFields, orderFields, serialNo);
                        }
                        order.setApprovalStatus(initialApprovalStatus);
                        order.setStage(stageConfigList.getFirst().getId());
                        order.setPos(nextPos + i);
                        logs.add(new LogDTO(currentOrg, order.getId(), currentUser, LogType.ADD, LogModule.ORDER_INDEX,
                                order.getName()));
                    }
                    orderMapper.batchInsert(orders);
                    orderFieldMapper.batchInsert(
                            orderFields.stream().map(field -> BeanUtils.copyBean(new OrderField(), field)).toList());
                    orderFieldBlobMapper.batchInsert(orderFieldBlobs.stream()
                            .map(field -> BeanUtils.copyBean(new OrderFieldBlob(), field)).toList());
                    // record logs
                    logService.batchAdd(logs);
                }
                case UPDATE -> {
                    List<String> ids = orders.stream().map(Order::getId).toList();
                    if (CollectionUtils.isEmpty(ids)) {
                        break;
                    }
                    //原数据
                    List<Order> originList = orderMapper.selectByIds(ids);
                    if (CollectionUtils.isEmpty(originList)) {
                        break;
                    }
                    Map<String, Order> originMaps = originList.stream()
                            .collect(Collectors.toMap(Order::getId, Function.identity()));
                    Map<String, List<BaseModuleFieldValue>> originFieldValueMap = orderFieldService
                            .getResourceFieldMap(ids, true);

                    List<OrderField> insertField = new ArrayList<>();
                    List<OrderFieldBlob> insertFieldBlob = new ArrayList<>();
                    SqlSession sqlSession = sqlSessionFactory.openSession(ExecutorType.BATCH);
                    ExtOrderMapper batchMapper = sqlSession.getMapper(ExtOrderMapper.class);
                    CommonMapper commonMapper = sqlSession.getMapper(CommonMapper.class);

                    if (CollectionUtils.isNotEmpty(orders)) {
                        orders.forEach(batchMapper::updateOrder);
                    }

                    if (CollectionUtils.isNotEmpty(orderFields)) {
                        List<OrderField> fieldList = orderFieldMapper
                                .selectByIds(orderFields.stream().map(BaseResourceSubField::getId).toList());
                        Map<String, OrderField> fieldMap = fieldList.stream()
                                .collect(Collectors.toMap(OrderField::getId, Function.identity()));
                        orderFields.forEach(orderField -> {
                            if (fieldMap.containsKey(orderField.getId())) {
                                commonMapper.updateCustomerField("sales_order_field", orderField);
                            } else {
                                insertField.add(BeanUtils.copyBean(new OrderField(), orderField));
                            }
                        });
                    }

                    if (CollectionUtils.isNotEmpty(orderFieldBlobs)) {
                        List<OrderFieldBlob> blobList = orderFieldBlobMapper
                                .selectByIds(orderFieldBlobs.stream().map(BaseResourceSubField::getId).toList());
                        Map<String, OrderFieldBlob> blobMap = blobList.stream()
                                .collect(Collectors.toMap(OrderFieldBlob::getId, Function.identity()));
                        orderFieldBlobs.forEach(orderFieldBlob -> {
                            if (blobMap.containsKey(orderFieldBlob.getId())) {
                                commonMapper.updateCustomerField("sales_order_field_blob", orderFieldBlob);
                            } else {
                                insertFieldBlob.add(BeanUtils.copyBean(new OrderFieldBlob(), orderFieldBlob));
                            }
                        });
                    }

                    sqlSession.flushStatements();
                    SqlSessionUtils.closeSqlSession(sqlSession, sqlSessionFactory);

                    if (CollectionUtils.isNotEmpty(insertField)) {
                        orderFieldMapper.batchInsert(insertField);
                    }
                    if (CollectionUtils.isNotEmpty(insertFieldBlob)) {
                        orderFieldBlobMapper.batchInsert(insertFieldBlob);
                    }

                    SqlSession currentSession = SqlSessionUtils.getSqlSession(sqlSessionFactory);
                    currentSession.clearCache();

                    Map<String, Order> modifiedMaps = orderMapper.selectByIds(ids).stream()
                            .collect(Collectors.toMap(Order::getId, Function.identity()));
                    Map<String, List<BaseModuleFieldValue>> modifiedFieldValueMap = orderFieldService
                            .getResourceFieldMap(ids, true);

                    ids.forEach(id -> {
                        Order originDate = originMaps.get(id);
                        Order modifiedDate = modifiedMaps.get(id);
                        baseService.handleUpdateLogWithSubTable(originDate, modifiedDate, originFieldValueMap.get(id),
                                modifiedFieldValueMap.get(id), id, modifiedDate.getName(),
                                Translator.get("products_info"), moduleFormConfigDTO);
                        LogContextInfo contextInfo = OperationLogContext.getContext();
                        if (contextInfo != null) {
                            LogDTO logDTO = new LogDTO(currentOrg, id, currentUser, LogType.UPDATE,
                                    LogModule.ORDER_INDEX, modifiedDate.getName());
                            logDTO.setOriginalValue(contextInfo.getOriginalValue());
                            logDTO.setModifiedValue(contextInfo.getModifiedValue());
                            logs.add(logDTO);
                            OperationLogContext.clear();
                        }
                    });
                    logService.batchAdd(logs);
                }
                }
                // 导入入口不持有事务，快照替换和图片引用更新应作为同一批次提交。
                transactionTemplate.executeWithoutResult(status -> {
                    if (importType == ImportType.UPDATE) {
                        LambdaQueryWrapper<OrderSnapshot> snapshotQuery = new LambdaQueryWrapper<>();
                        snapshotQuery.in(OrderSnapshot::getOrderId,
                                orders.stream().map(Order::getId).toList());
                        deleteBusinessSnapshots(snapshotQuery, currentOrg);
                    }
                    List<OrderGetResponse> orderGetResponses = batchGetSimpleByIds(
                            orders.stream().map(Order::getId).toList());
                    orderGetResponses.forEach(response -> {
                        // 保存表单配置快照
                        List<BaseModuleFieldValue> resolveFieldValues = moduleFormService.resolveSnapshotFields(
                                response.getModuleFields(), moduleFormConfigDTO, orderFieldService, response.getId());
                        OrderGetResponse orderGetResponse = get(response, resolveFieldValues, moduleFormConfigDTO);
                        saveSnapshot(response, saveModuleFormConfigDTO, orderGetResponse);
                    });
                });
            };
            CustomFieldImportEventListener<Order> eventListener = new CustomFieldImportEventListener<>(fields,
                    Order.class, currentOrg, currentUser,
                    "sales_order_field", "sales_order_field_blob", afterDo, 2000,
                    mergeCellEventListener.getMergeCellMap(), mergeCellEventListener.getMergeRowDataMap(),
                    request.getImportType());
            FastExcelFactory.read(file.getInputStream(), eventListener).headRowNumber(headRowNumber)
                    .ignoreEmptyRow(true).sheet().doRead();
            return ImportResponse.builder().errorMessages(eventListener.getErrList())
                    .successCount(eventListener.getSuccessCount()).failCount(eventListener.getErrList().size()).build();
        } catch (Exception e) {
            log.error("customer import error: {}", e.getMessage());
            throw new GenericException("导入异常，请检查文件数据！" + e);
        }
    }
}
