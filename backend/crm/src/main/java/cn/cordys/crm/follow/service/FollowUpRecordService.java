package cn.cordys.crm.follow.service;

import cn.cordys.aspectj.annotation.OperationLog;
import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.aspectj.constants.LogType;
import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.common.constants.BusinessModuleField;
import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.FormKeyConstants;
import cn.cordys.common.constants.InternalUser;
import cn.cordys.common.constants.OperationFailure;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.domain.BaseModuleFieldValue;
import cn.cordys.common.dto.DeptDataPermissionDTO;
import cn.cordys.common.dto.OptionDTO;
import cn.cordys.common.dto.ResourceTabEnableDTO;
import cn.cordys.common.dto.RolePermissionDTO;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.pager.PageUtils;
import cn.cordys.common.pager.PagerWithOption;
import cn.cordys.common.permission.PermissionCache;
import cn.cordys.common.permission.PermissionUtils;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.statistic.ListStatisticRequest;
import cn.cordys.common.statistic.ListStatisticResponse;
import cn.cordys.common.statistic.ListStatisticService;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.common.util.Translator;
import cn.cordys.context.OrganizationContext;
import cn.cordys.crm.customer.domain.Customer;
import cn.cordys.crm.follow.constants.FollowUpPlanType;
import cn.cordys.crm.follow.domain.FollowUpRecord;
import cn.cordys.crm.follow.dto.request.FollowUpRecordAddRequest;
import cn.cordys.crm.follow.dto.request.FollowUpRecordPageRequest;
import cn.cordys.crm.follow.dto.request.FollowUpRecordUpdateRequest;
import cn.cordys.crm.follow.dto.request.RecordHomePageRequest;
import cn.cordys.crm.follow.dto.response.FollowUpRecordDetailResponse;
import cn.cordys.crm.follow.dto.response.FollowUpRecordListResponse;
import cn.cordys.crm.follow.mapper.ExtFollowUpRecordMapper;
import cn.cordys.crm.lead.domain.Lead;
import cn.cordys.crm.opportunity.domain.Opportunity;
import cn.cordys.crm.system.constants.NotificationConstants;
import cn.cordys.crm.system.dto.response.ModuleFormConfigDTO;
import cn.cordys.crm.system.dto.response.UserResponse;
import cn.cordys.crm.system.notice.CommonNoticeSendService;
import cn.cordys.crm.system.notice.common.NoticeSendContext;
import cn.cordys.crm.system.service.ModuleFormCacheService;
import cn.cordys.crm.system.service.ModuleFormService;
import cn.cordys.crm.system.service.StatisticFieldService;
import cn.cordys.crm.system.service.StatisticFieldService.StatisticHostScope;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import cn.cordys.security.SessionUtils;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import jakarta.annotation.Resource;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

@Service
@Transactional(rollbackFor = Exception.class)
public class FollowUpRecordService extends BaseFollowUpService {
    @Resource
    private BaseMapper<FollowUpRecord> followUpRecordMapper;
    @Resource
    private StatisticFieldService statisticFieldService;
    @Resource
    private FollowUpRecordFieldService followUpRecordFieldService;
    @Resource
    private FollowUpPlanService followUpPlanService;
    @Resource
    private ExtFollowUpRecordMapper extFollowUpRecordMapper;
    @Resource
    private ListStatisticService listStatisticService;
    @Resource
    private BaseMapper<Customer> customerMapper;
    @Resource
    private BaseMapper<Opportunity> opportunityMapper;
    @Resource
    private BaseMapper<Lead> leadMapper;
    @Resource
    private ModuleFormCacheService moduleFormCacheService;
    @Resource
    private ModuleFormService moduleFormService;
    @Resource
    private CommonNoticeSendService commonNoticeSendService;
    @Resource
    private PermissionCache permissionCache;

    /**
     * 添加跟进记录
     */
    @OperationLog(module = LogModule.FOLLOW_UP_RECORD, type = LogType.ADD, operator = "{#userId}")
    public FollowUpRecord add(FollowUpRecordAddRequest request, String userId, String orgId) {
        Opportunity opportunity = checkAddResourcePermission(request, userId, orgId);
        if (StringUtils.isNotBlank(request.getSourcePlanId())) {
            followUpPlanService.markConverted(request.getSourcePlanId(), userId, orgId);
        }
        FollowUpRecord followUpRecord = BeanUtils.copyBean(new FollowUpRecord(), request);
        if (opportunity != null && Strings.CS.equals(orgId, opportunity.getOrganizationId())
                && StringUtils.isBlank(opportunity.getCustomerId())) {
            if (StringUtils.isBlank(followUpRecord.getCustomerId())) {
                followUpRecord.setCustomerId(null);
            }
            followUpRecord.setContactId(null);
        }
        long time = System.currentTimeMillis();
        followUpRecord.setCreateTime(time);
        followUpRecord.setUpdateTime(time);
        followUpRecord.setUpdateUser(userId);
        followUpRecord.setCreateUser(userId);
        followUpRecord.setId(IDGenerator.nextStr());
        followUpRecord.setOrganizationId(orgId);
        followUpRecord.setCommentCount(0L);
        if (StringUtils.isBlank(request.getOwner())) {
            followUpRecord.setOwner(userId);
        }

        //保存自定义字段
        followUpRecordFieldService.saveModuleField(followUpRecord, orgId, userId, request.getModuleFields(), false);

        followUpRecordMapper.insert(followUpRecord);

        // 统计字段: 本条记录刚建好, 先按各统计字段的空值口径把值行落一次
        statisticFieldService.refreshDataStatisticFields(FormKey.FOLLOW_RECORD.getKey(), followUpRecord.getId(), orgId);
        // 统计字段: 新数据可能关联到了别的表单记录, 被关联记录的统计值要跟着重算
        statisticFieldService.refreshByRelatedDataChange(FormKey.FOLLOW_RECORD.getKey(), followUpRecord.getId(), orgId);
        refreshLatestFollowUp(followUpRecord);

        String followUpName = getFollowUpName(followUpRecord);
        baseService.handleAddLog(followUpRecord, request.getModuleFields(),
                StringUtils.defaultIfBlank(followUpName, Translator.get("add_follow_up_record")));

        // 消息通知: 模板中的 ${name} 取关联的客户/商机/线索名称，${type} 区分客户/线索/商机
        sendRecordNotice(NotificationConstants.Event.FOLLOW_UP_RECORD_ADD, userId, orgId, true,
                null, null, followUpRecord,
                withResourceName(request.getModuleFields(), followUpName));

        return followUpRecord;
    }

    private Opportunity checkAddResourcePermission(FollowUpRecordAddRequest request, String userId, String orgId) {
        String opportunityId = request.getOpportunityId();
        String customerId = request.getCustomerId();
        if (Strings.CI.equals(userId, InternalUser.ADMIN.getValue())) {
            Opportunity opportunity = StringUtils.isBlank(opportunityId) ? null
                    : opportunityMapper.selectByPrimaryKey(opportunityId);
            if (opportunity != null && Strings.CS.equals(orgId, opportunity.getOrganizationId())
                    && StringUtils.isNotBlank(customerId) && !Strings.CS.equals(customerId, opportunity.getCustomerId())) {
                getFollowCustomer(customerId, orgId);
            }
            return opportunity;
        }
        return checkRelatedPermission(customerId, opportunityId, request.getClueId(), userId, orgId);
    }

    private Opportunity checkRelatedPermission(String customerId, String opportunityId, String leadId,
            String userId, String orgId) {
        if (StringUtils.isAnyBlank(userId, orgId) || StringUtils.isAllBlank(customerId, leadId, opportunityId)) {
            throw new GenericException(CrmHttpResultCode.DATA_PERMISSION_FORBIDDEN_ERROR);
        }

        if (StringUtils.isNotBlank(leadId)) {
            Lead lead = leadMapper.selectByPrimaryKey(leadId);
            if (lead == null || !orgId.equals(lead.getOrganizationId()) || BooleanUtils.isTrue(lead.getInSharedPool())
                    || !hasFollowDataPermission(orgId, userId, PermissionConstants.LEAD_MANAGEMENT_READ,
                            lead.getOwner())) {
                throw new GenericException(CrmHttpResultCode.DATA_PERMISSION_FORBIDDEN_ERROR);
            }
        }
        if (StringUtils.isBlank(opportunityId)) {
            checkCustomerRecordWritePermission(customerId, userId, orgId);
            return null;
        }

        Opportunity opportunity = opportunityMapper.selectByPrimaryKey(opportunityId);
        if (opportunity == null || !orgId.equals(opportunity.getOrganizationId())
                || !hasFollowDataPermission(orgId, userId, PermissionConstants.OPPORTUNITY_MANAGEMENT_READ,
                        opportunity.getOwner())) {
            throw new GenericException(CrmHttpResultCode.DATA_PERMISSION_FORBIDDEN_ERROR);
        }

        if (StringUtils.isNotBlank(customerId)) {
            // 手选其他客户会在客户侧新增跟进，沿用客户跟进权限。
            if (!Strings.CS.equals(customerId, opportunity.getCustomerId())) {
                checkCustomerRecordWritePermission(customerId, userId, orgId);
                return opportunity;
            }
            Customer customer = customerMapper.selectByPrimaryKey(customerId);
            if (customer == null || !orgId.equals(customer.getOrganizationId())) {
                throw new GenericException(CrmHttpResultCode.DATA_PERMISSION_FORBIDDEN_ERROR);
            }
        }
        return opportunity;
    }

    private String getFollowUpName(FollowUpRecord record) {
        return getFollowUpName(record.getType(), record.getCustomerId(), record.getOpportunityId(), record.getClueId());
    }

    /**
     * 发送跟进记录通知：在公共发送入口基础上，按关联对象类型补充模板参数 ${type}(客户/线索/商机)。
     *
     * @param eventOnly 是否仅按本次 event 发送(false 时比较全部触发配置，供编辑类事件使用)
     */
    private void sendRecordNotice(String action, String operatorId, String orgId, boolean eventOnly,
            FollowUpRecord oldRecord, List<BaseModuleFieldValue> oldFields,
            FollowUpRecord newRecord, List<BaseModuleFieldValue> newFields) {
        Map<String, Object> oldValues = buildNoticeValues(oldRecord, oldFields);
        Map<String, Object> newValues = buildNoticeValues(newRecord, newFields);
        Map<String, Object> resourceValues = newRecord != null ? newValues : oldValues;
        if (resourceValues.isEmpty()) {
            return;
        }
        FollowUpRecord typeRecord = newRecord != null ? newRecord : oldRecord;
        commonNoticeSendService.sendNoticeByConfig(NoticeSendContext.builder()
                .taskType(NotificationConstants.Module.FOLLOW_UP)
                .action(action)
                .operatorId(operatorId)
                .organizationId(orgId)
                .resourceId(objToStr(resourceValues.get("id")))
                .resourceName(objToStr(resourceValues.get("name")))
                .oldValues(oldValues)
                .newValues(newValues)
                .paramMap(relatedTypeParam(typeRecord.getType(), typeRecord.getCustomerId(),
                        typeRecord.getOpportunityId(), typeRecord.getClueId()))
                .excludeSelf(true)
                .eventOnly(eventOnly)
                .build());
    }

    /**
     * 更新跟进记录
     */
    @OperationLog(module = LogModule.FOLLOW_UP_RECORD, type = LogType.UPDATE, resourceId = "{#request.id}")
    public FollowUpRecord update(FollowUpRecordUpdateRequest request, String userId, String orgId) {
        FollowUpRecord followUpRecord = followUpRecordMapper.selectByPrimaryKey(request.getId());
        Optional.ofNullable(followUpRecord).ifPresentOrElse(record -> {
            FollowUpRecord newRecord = BeanUtils.copyBean(new FollowUpRecord(), record);
            FollowUpRecord updateFollowUpRecord = newRecord(newRecord, request, userId);
            boolean moved = checkReassignment(record, updateFollowUpRecord, userId, orgId);
            // 获取模块字段
            List<BaseModuleFieldValue> originCustomerFields = followUpRecordFieldService
                    .getModuleFieldValuesByResourceId(request.getId());
            // 统计字段: 关联字段在下面会被覆盖, 改之前先把它当前指向的宿主捕下来 ——
            // 改成别的关联对象时, 变更前那条宿主的统计值会偏大, 而改完就再也查不出它了
            StatisticHostScope statisticScope = statisticFieldService.captureRelatedHosts(
                    FormKey.FOLLOW_RECORD.getKey(), List.of(request.getId()), orgId);
            //更新模块字段
            updateModuleField(updateFollowUpRecord, request.getModuleFields(), orgId, userId);
            updateFollowUpRecord.setUpdateTime(System.currentTimeMillis());
            followUpRecordMapper.update(updateFollowUpRecord);
            boolean clearTime = request.shouldClearFollowTime();
            if (clearTime) {
                extFollowUpRecordMapper.clearFollowTime(request.getId());
            } else if (request.getFollowTime() == null) {
                updateFollowUpRecord.setFollowTime(followUpRecord.getFollowTime());
            }
            // 统计字段: 改前改后关联到的宿主记录都要重算(关联没动时这两批是同一批, 去重后只算一次)
            statisticFieldService.refreshAfterRelatedChange(statisticScope, List.of(request.getId()));
            boolean summaryChanged = changed(request.getFollowTime(), record.getFollowTime())
                    || changed(request.getOwner(), record.getOwner());
            if (clearTime) {
                restoreAfterRemoval(record);
            }
            if (moved || (!clearTime && summaryChanged)) {
                // 局部更新会省略关联 ID。清空日期时旧档案已回填，只需刷新新挂入的档案。
                FollowUpRecord saved = followUpRecordMapper.selectByPrimaryKey(request.getId());
                if (moved && !clearTime) {
                    restoreAfterRemoval(changedRelations(record, saved));
                }
                refreshLatestFollowUp(!clearTime && summaryChanged ? saved : changedRelations(saved, record));
            }
            String followUpName = getFollowUpName(updateFollowUpRecord);
            baseService.handleUpdateLog(followUpRecord, updateFollowUpRecord, originCustomerFields,
                    request.getModuleFields(), followUpRecord.getId(),
                    StringUtils.defaultIfBlank(followUpName, Translator.get("update_follow_up_record")));

            // 消息通知: old 取改前实体与改前字段值, new 取改后实体与改后字段值
            sendRecordNotice(NotificationConstants.Event.FOLLOW_UP_RECORD_UPDATE, userId, orgId, false,
                    followUpRecord, originCustomerFields, updateFollowUpRecord,
                    withResourceName(request.getModuleFields(), followUpName));
        }, () -> {
            throw GenericException.withReason(OperationFailure.RESOURCE_NOT_FOUND, "record_not_found");
        });

        return followUpRecordMapper.selectByPrimaryKey(request.getId());
    }

    private static boolean changed(Object submitted, Object previous) {
        return submitted != null && !Objects.equals(submitted, previous);
    }

    /**
     * 改挂前核验目标档案的写入范围。选择性更新省略的关联仍会保留，按变更后实际生效的类型校验。
     */
    private boolean checkReassignment(FollowUpRecord old, FollowUpRecord request, String userId, String orgId) {
        boolean typeChanged = changed(request.getType(), old.getType());
        if (FollowUpPlanType.CLUE.name().equals(request.getType())) {
            if (!typeChanged && !changed(request.getClueId(), old.getClueId())) {
                return false;
            }
            String leadId = request.getClueId() == null ? old.getClueId() : request.getClueId();
            checkRelatedPermission(null, null, leadId, userId, orgId);
        } else {
            if (!typeChanged && !changed(request.getCustomerId(), old.getCustomerId())
                    && !changed(request.getOpportunityId(), old.getOpportunityId())) {
                return false;
            }
            String customerId = request.getCustomerId() == null ? old.getCustomerId() : request.getCustomerId();
            String opportunityId = request.getOpportunityId() == null ? old.getOpportunityId()
                    : request.getOpportunityId();
            checkRelatedPermission(customerId, opportunityId, null, userId, orgId);
        }
        return true;
    }

    /**
     * 仅保留单侧关联，同时保留原跟进人、时间和组织供条件更新校验。只换商机时不改写同一客户的摘要。
     */
    private static FollowUpRecord changedRelations(FollowUpRecord source, FollowUpRecord other) {
        if (!Objects.equals(source.getType(), other.getType())) {
            return source;
        }
        FollowUpRecord links = BeanUtils.copyBean(new FollowUpRecord(), source);
        if (Objects.equals(source.getCustomerId(), other.getCustomerId())) {
            links.setCustomerId(null);
        }
        if (Objects.equals(source.getOpportunityId(), other.getOpportunityId())) {
            links.setOpportunityId(null);
        }
        if (Objects.equals(source.getClueId(), other.getClueId())) {
            links.setClueId(null);
        }
        return links;
    }

    private void updateModuleField(FollowUpRecord updateFollowUpRecord, List<BaseModuleFieldValue> moduleFields,
            String orgId, String userId) {
        if (moduleFields == null) {
            // 如果为 null，则不更新
            return;
        }
        // 先删除
        followUpRecordFieldService.deleteByResourceId(updateFollowUpRecord.getId());
        // 再保存
        followUpRecordFieldService.saveModuleField(updateFollowUpRecord, orgId, userId, moduleFields, true);
    }

    private FollowUpRecord newRecord(FollowUpRecord record, FollowUpRecordUpdateRequest request, String userId) {
        boolean lead = FollowUpPlanType.CLUE.name().equals(request.getType());
        if (!lead && !FollowUpPlanType.CUSTOMER.name().equals(request.getType())) {
            throw new GenericException(CrmHttpResultCode.VALIDATE_FAILED);
        }
        boolean switched = !request.getType().equals(record.getType());
        record.setCustomerId(relationId(request.getCustomerId(), record.getCustomerId(), !lead, switched));
        record.setOpportunityId(relationId(request.getOpportunityId(), record.getOpportunityId(), !lead, switched));
        record.setContactId(relationId(request.getContactId(), record.getContactId(), !lead, switched));
        record.setClueId(relationId(request.getClueId(), record.getClueId(), lead, switched));
        record.setType(request.getType());
        record.setOwner(request.getOwner());
        record.setFollowTime(request.getFollowTime());
        record.setFollowMethod(request.getFollowMethod());
        record.setContent(request.getContent());
        record.setUpdateTime(System.currentTimeMillis());
        record.setUpdateUser(userId);
        return record;
    }

    /**
     * 与两端表单一致，空字符串解除关联。选择性更新会跳过 null，只有同类型的有效关联可省略保留。
     * 客户端回传原关联时清除已隐藏的值，不允许通过隐藏字段改挂到其他档案。
     */
    private static String relationId(String submitted, String previous, boolean active, boolean switched) {
        if (active) {
            return switched ? StringUtils.defaultString(submitted) : submitted;
        }
        if (StringUtils.isNotBlank(submitted) && !submitted.equals(previous)) {
            throw new GenericException(CrmHttpResultCode.DATA_PERMISSION_FORBIDDEN_ERROR);
        }
        return StringUtils.isNotBlank(previous) ? "" : null;
    }

    /**
     * 池/公海 跟进记录列表查询
     */
    public PagerWithOption<List<FollowUpRecordListResponse>> poolList(FollowUpRecordPageRequest request, String userId,
            String orgId, String resourceType, String type) {
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        List<FollowUpRecordListResponse> list = extFollowUpRecordMapper.selectPoolList(request, userId, orgId,
                resourceType, type);
        buildListData(list, orgId);

        // 处理自定义字段选项数据
        ModuleFormConfigDTO customerFormConfig = moduleFormCacheService
                .getBusinessFormConfig(FormKey.FOLLOW_RECORD.getKey(), orgId);
        // 获取所有模块字段的值
        List<BaseModuleFieldValue> moduleFieldValues = moduleFormService.getBaseModuleFieldValues(list,
                FollowUpRecordListResponse::getModuleFields);
        // 获取选项值对应的 option
        Map<String, List<OptionDTO>> optionMap = moduleFormService.getOptionMap(customerFormConfig, moduleFieldValues);

        // 补充负责人选项
        List<OptionDTO> ownerFieldOption = moduleFormService.getBusinessFieldOption(list,
                FollowUpRecordListResponse::getOwner, FollowUpRecordListResponse::getOwnerName);
        optionMap.put(BusinessModuleField.OPPORTUNITY_OWNER.getBusinessKey(), ownerFieldOption);

        // 联系人
        List<OptionDTO> contactFieldOption = moduleFormService.getBusinessFieldOption(list,
                FollowUpRecordListResponse::getContactId, FollowUpRecordListResponse::getContactName);
        optionMap.put(BusinessModuleField.OPPORTUNITY_CONTACT.getBusinessKey(), contactFieldOption);

        return PageUtils.setPageInfoWithOption(page, list, optionMap);
    }

    public List<FollowUpRecordListResponse> buildListData(List<FollowUpRecordListResponse> list, String orgId) {
        List<String> ids = list.stream().map(FollowUpRecordListResponse::getId).toList();
        Map<String, List<BaseModuleFieldValue>> recordCustomFieldMap = followUpRecordFieldService
                .getResourceFieldMap(ids, true);
        Map<String, List<BaseModuleFieldValue>> resolveFvMap = followUpRecordFieldService.setBusinessRefFieldValue(list,
                moduleFormService.getFlattenFormFields(FormKey.FOLLOW_RECORD.getKey(), orgId), recordCustomFieldMap);

        List<String> createUserIds = list.stream().map(FollowUpRecordListResponse::getCreateUser).toList();
        List<String> updateUserIds = list.stream().map(FollowUpRecordListResponse::getUpdateUser).toList();
        List<String> ownerIds = list.stream().map(FollowUpRecordListResponse::getOwner).toList();
        List<String> userIds = Stream.of(createUserIds, updateUserIds, ownerIds)
                .flatMap(Collection::stream)
                .distinct()
                .toList();
        Map<String, String> userNameMap = baseService.getUserNameMap(userIds);

        List<String> contactIds = list.stream().map(FollowUpRecordListResponse::getContactId).toList();
        Map<String, String> contactMap = baseService.getContactMap(contactIds);

        Map<String, UserResponse> userDeptMap = baseService.getUserDepAndPhoneByUserIds(ownerIds, orgId);

        List<String> customerIds = list.stream().map(FollowUpRecordListResponse::getCustomerId).toList();
        Map<String, String> customerMap = baseService.getCustomerMap(customerIds);

        List<String> opportunityIds = list.stream().map(FollowUpRecordListResponse::getOpportunityId).toList();
        Map<String, String> opportunityMap = baseService.getOpportunityMap(opportunityIds);

        List<String> leadIds = list.stream().map(FollowUpRecordListResponse::getClueId).toList();
        Map<String, String> leadMap = baseService.getLeadMap(leadIds);

        list.forEach(recordListResponse -> {
            // 获取自定义字段
            List<BaseModuleFieldValue> customerFields = resolveFvMap.get(recordListResponse.getId());
            recordListResponse.setModuleFields(customerFields);

            recordListResponse.setCreateUserName(userNameMap.get(recordListResponse.getCreateUser()));
            recordListResponse.setUpdateUserName(userNameMap.get(recordListResponse.getUpdateUser()));
            recordListResponse.setOwnerName(userNameMap.get(recordListResponse.getOwner()));
            recordListResponse.setContactName(contactMap.get(recordListResponse.getContactId()));
            recordListResponse.setCustomerName(customerMap.get(recordListResponse.getCustomerId()));
            recordListResponse.setOpportunityName(opportunityMap.get(recordListResponse.getOpportunityId()));
            recordListResponse.setClueName(leadMap.get(recordListResponse.getClueId()));
            recordListResponse.setResourceType(recordListResponse.getType());

            UserResponse userResponse = userDeptMap.get(recordListResponse.getOwner());
            if (userResponse != null) {
                recordListResponse.setDepartmentId(userResponse.getDepartmentId());
                recordListResponse.setDepartmentName(userResponse.getDepartmentName());
            }
        });
        return list;
    }

    /**
     * 获取跟进记录详情
     */
    public FollowUpRecordDetailResponse get(String id, String orgId) {
        FollowUpRecord followUpRecord = followUpRecordMapper.selectByPrimaryKey(id);
        if (followUpRecord == null) {
            throw OperationFailure.RESOURCE_NOT_FOUND.exception("record_not_found");
        }
        FollowUpRecordDetailResponse response = BeanUtils.copyBean(new FollowUpRecordDetailResponse(), followUpRecord);
        buildListData(List.of(response), orgId);

        ModuleFormConfigDTO customerFormConfig = moduleFormCacheService
                .getBusinessFormConfig(FormKey.FOLLOW_RECORD.getKey(), orgId);
        // 获取所有模块字段的值
        List<BaseModuleFieldValue> moduleFieldValues = moduleFormService.getBaseModuleFieldValues(List.of(response),
                FollowUpRecordDetailResponse::getModuleFields);
        moduleFieldValues = followUpRecordFieldService.setBusinessRefFieldValue(List.of(response),
                moduleFormService.getFlattenFormFields(FormKey.FOLLOW_RECORD.getKey(),
                        followUpRecord.getOrganizationId()),
                new HashMap<>(Map.of(id, moduleFieldValues))).get(id);
        Map<String, List<OptionDTO>> optionMap = moduleFormService.getOptionMap(customerFormConfig, moduleFieldValues);

        // 补充负责人选项
        List<OptionDTO> ownerFieldOption = moduleFormService.getBusinessFieldOption(response,
                FollowUpRecordDetailResponse::getOwner, FollowUpRecordDetailResponse::getOwnerName);
        optionMap.put(BusinessModuleField.FOLLOW_RECORD_OWNER.getBusinessKey(), ownerFieldOption);

        // 联系人
        List<OptionDTO> contactFieldOption = moduleFormService.getBusinessFieldOption(response,
                FollowUpRecordDetailResponse::getContactId, FollowUpRecordDetailResponse::getContactName);
        optionMap.put(BusinessModuleField.FOLLOW_RECORD_CONTACT.getBusinessKey(), contactFieldOption);

        //客户
        List<OptionDTO> customerOption = moduleFormService.getBusinessFieldOption(response,
                FollowUpRecordDetailResponse::getCustomerId, FollowUpRecordDetailResponse::getCustomerName);
        optionMap.put(BusinessModuleField.FOLLOW_RECORD_CUSTOMER.getBusinessKey(), customerOption);

        //商机
        List<OptionDTO> opportunityOption = moduleFormService.getBusinessFieldOption(response,
                FollowUpRecordDetailResponse::getOpportunityId, FollowUpRecordDetailResponse::getOpportunityName);
        optionMap.put(BusinessModuleField.FOLLOW_RECORD_OPPORTUNITY.getBusinessKey(), opportunityOption);

        //线索
        List<OptionDTO> leadOption = moduleFormService.getBusinessFieldOption(response,
                FollowUpRecordDetailResponse::getClueId, FollowUpRecordDetailResponse::getClueName);
        optionMap.put(BusinessModuleField.FOLLOW_RECORD_CLUE.getBusinessKey(), leadOption);

        response.setOptionMap(optionMap);

        // 附件信息
        response.setAttachmentMap(moduleFormService.getAttachmentMap(customerFormConfig, moduleFieldValues));
        return response;
    }

    /**
     * 跟进记录
     */
    public PagerWithOption<List<FollowUpRecordListResponse>> list(FollowUpRecordPageRequest request, String userId,
            String orgId, String resourceType, String type) {
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        List<FollowUpRecordListResponse> list = extFollowUpRecordMapper.selectList(request, userId, orgId, resourceType,
                type);
        buildListData(list, orgId);
        Map<String, List<OptionDTO>> optionMap = buildOptionMap(orgId, list);
        return PageUtils.setPageInfoWithOption(page, list, optionMap);
    }

    /**
     * 跟进记录的汇总列表
     *
     * @param request                请求参数
     * @param userId                 用户ID
     * @param orgId                  组织ID
     * @param dataPermission 跟进记录数据权限
     * @return 记录的汇总列表
     */
    public PagerWithOption<List<FollowUpRecordListResponse>> totalList(RecordHomePageRequest request, String userId,
            String orgId, DeptDataPermissionDTO dataPermission) {
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        // 解析当前用户数据权限
        List<FollowUpRecordListResponse> recordList = extFollowUpRecordMapper.selectTotalList(request, userId, orgId,
                dataPermission);
        buildListData(recordList, orgId);
        Map<String, List<OptionDTO>> optionMap = buildOptionMap(orgId, recordList);
        return PageUtils.setPageInfoWithOption(page, recordList, optionMap);
    }

    public ListStatisticResponse searchStatistic(ListStatisticRequest request, String userId, String orgId,
            DeptDataPermissionDTO dataPermission) {
        return listStatisticService.aggregate(FormKey.FOLLOW_RECORD, request, userId, orgId, dataPermission,
                extFollowUpRecordMapper, new ListStatisticResponse());
    }

    /**
     * 处理选项数据
     *
     * @param orgId      组织ID
     * @param recordList 记录列表
     * @return 选项集合
     */
    public Map<String, List<OptionDTO>> buildOptionMap(String orgId, List<FollowUpRecordListResponse> recordList) {
        // 处理自定义字段选项数据
        ModuleFormConfigDTO customerFormConfig = moduleFormCacheService
                .getBusinessFormConfig(FormKey.FOLLOW_RECORD.getKey(), orgId);
        // 获取所有模块字段的值
        List<BaseModuleFieldValue> moduleFieldValues = moduleFormService.getBaseModuleFieldValues(recordList,
                FollowUpRecordListResponse::getModuleFields);
        // 获取选项值对应的 option
        Map<String, List<OptionDTO>> optionMap = moduleFormService.getOptionMap(customerFormConfig, moduleFieldValues);
        // 补充负责人选项
        List<OptionDTO> ownerFieldOption = moduleFormService.getBusinessFieldOption(recordList,
                FollowUpRecordListResponse::getOwner, FollowUpRecordListResponse::getOwnerName);
        optionMap.put(BusinessModuleField.OPPORTUNITY_OWNER.getBusinessKey(), ownerFieldOption);
        // 联系人
        List<OptionDTO> contactFieldOption = moduleFormService.getBusinessFieldOption(recordList,
                FollowUpRecordListResponse::getContactId, FollowUpRecordListResponse::getContactName);
        optionMap.put(BusinessModuleField.OPPORTUNITY_CONTACT.getBusinessKey(), contactFieldOption);
        return optionMap;
    }

    /**
     * 删除跟进记录
     */
    @OperationLog(module = LogModule.FOLLOW_UP_RECORD, type = LogType.DELETE, resourceId = "{#id}")
    public void delete(String id) {
        FollowUpRecord followUpRecord = followUpRecordMapper.selectByPrimaryKey(id);
        if (followUpRecord == null) {
            throw GenericException.withReason(OperationFailure.RESOURCE_NOT_FOUND, "record_not_found");
        }
        deleteByIds(List.of(id));
        restoreAfterRemoval(followUpRecord);

        // 设置操作对象
        OperationLogContext.setResourceName(Translator.get("delete_follow_up_record"));

        // 消息通知
        sendRecordNotice(NotificationConstants.Event.FOLLOW_UP_RECORD_DELETE, SessionUtils.getUserId(),
                followUpRecord.getOrganizationId(), true,
                followUpRecord, withResourceName(null, getFollowUpName(followUpRecord)), null, null);
    }

    /**
     * 删除记录或清空跟进日期后，按原关联分别回填仍属于这次跟进的档案摘要。
     */
    private void restoreAfterRemoval(FollowUpRecord old) {
        if (FollowUpPlanType.CUSTOMER.name().equals(old.getType())) {
            if (StringUtils.isNotBlank(old.getCustomerId())) {
                extFollowUpRecordMapper.restoreCustomerIfLatest(old);
            }
            if (StringUtils.isNotBlank(old.getOpportunityId())) {
                extFollowUpRecordMapper.restoreOpportunityIfLatest(old);
            }
        } else if (FollowUpPlanType.CLUE.name().equals(old.getType()) && StringUtils.isNotBlank(old.getClueId())) {
            extFollowUpRecordMapper.restoreLeadIfLatest(old);
        }
    }

    /**
     * 跟进写入后，分别按各关联资源的最新记录同步时间和跟进人。补录历史跟进时两者必须来自同一条记录。
     */
    private void refreshLatestFollowUp(FollowUpRecord followUpRecord) {
        switch (followUpRecord.getType()) {
        case "CUSTOMER" -> updateCustomerOrOpportunity(followUpRecord);
        case "CLUE" -> updateLead(followUpRecord);
        default -> {
        }
        }
    }

    /**
     * 更新线索的最新跟进时间和跟进人。
     */
    private void updateLead(FollowUpRecord followUpRecord) {
        if (StringUtils.isNotBlank(followUpRecord.getClueId())) {
            FollowUpRecord record = extFollowUpRecordMapper.selectRecord(null, null, followUpRecord.getClueId(),
                    followUpRecord.getOrganizationId(), "CLUE");
            Optional.ofNullable(record).ifPresent(r -> {
                Lead lead = new Lead();
                lead.setId(r.getClueId());
                lead.setFollowTime(r.getFollowTime());
                lead.setFollower(r.getOwner());
                leadMapper.update(lead);
            });
        }
    }

    /**
     * 更新客户&amp;商机 最近跟进时间&amp;最近跟进人
     */
    private void updateCustomerOrOpportunity(FollowUpRecord followUpRecord) {
        if (StringUtils.isNotBlank(followUpRecord.getCustomerId())) {
            FollowUpRecord record = extFollowUpRecordMapper.selectRecord(followUpRecord.getCustomerId(), null, null,
                    followUpRecord.getOrganizationId(), "CUSTOMER");
            Optional.ofNullable(record).ifPresent(r -> {
                Customer customer = new Customer();
                customer.setId(r.getCustomerId());
                customer.setFollowTime(r.getFollowTime());
                customer.setFollower(r.getOwner());
                customerMapper.update(customer);
            });
        }

        if (StringUtils.isNotBlank(followUpRecord.getOpportunityId())) {
            FollowUpRecord record = extFollowUpRecordMapper.selectRecord(null, followUpRecord.getOpportunityId(), null,
                    followUpRecord.getOrganizationId(), "CUSTOMER");
            Optional.ofNullable(record).ifPresent(r -> {
                Opportunity opportunity = new Opportunity();
                opportunity.setId(r.getOpportunityId());
                opportunity.setFollowTime(r.getFollowTime());
                opportunity.setFollower(r.getOwner());
                opportunityMapper.update(opportunity);
            });
        }
    }

    public void deleteByCustomerIds(List<String> customerIds) {
        if (CollectionUtils.isEmpty(customerIds)) {
            return;
        }
        List<String> ids = getByCustomerIds(customerIds)
                .stream()
                .map(FollowUpRecord::getId)
                .toList();
        deleteByIds(ids);
    }

    private void deleteByIds(List<String> ids) {
        if (ids.isEmpty()) {
            return;
        }
        // 删除会同时带走关联字段的值, 所以「这些记录关联了谁」只能删前先捕; 重算又要等删完才准。
        // 放在这里而不是三个公开入口上: 删除、按客户级联、按线索级联最后都汇到这一处。
        StatisticHostScope statisticScope = statisticFieldService.captureRelatedHosts(
                FormKey.FOLLOW_RECORD.getKey(), ids, OrganizationContext.getOrganizationId());
        followUpRecordFieldService.deleteByResourceIds(ids);
        followUpRecordMapper.deleteByIds(ids);
        statisticFieldService.refreshAfterRelatedDelete(statisticScope);
    }

    private List<FollowUpRecord> getByCustomerIds(List<String> customerIds) {
        LambdaQueryWrapper<FollowUpRecord> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.in(FollowUpRecord::getCustomerId, customerIds);
        queryWrapper.eq(FollowUpRecord::getType, FollowUpPlanType.CUSTOMER.name());
        return followUpRecordMapper.selectListByLambda(queryWrapper);
    }

    private List<FollowUpRecord> getByLeadIds(List<String> leadIds) {
        LambdaQueryWrapper<FollowUpRecord> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.in(FollowUpRecord::getClueId, leadIds);
        queryWrapper.eq(FollowUpRecord::getType, FollowUpPlanType.CLUE.name());
        return followUpRecordMapper.selectListByLambda(queryWrapper);
    }

    public void deleteByLeadIds(List<String> leadIds) {
        if (CollectionUtils.isEmpty(leadIds)) {
            return;
        }
        List<String> ids = getByLeadIds(leadIds)
                .stream()
                .map(FollowUpRecord::getId)
                .toList();
        deleteByIds(ids);
    }

    /**
     * 获取跟进记录对应数据权限配置
     *
     * @param currentUser    当前用户ID
     * @param organizationId 组织ID
     * @return 数据权限配置
     */
    public ResourceTabEnableDTO getTabEnableConfig(String currentUser, String organizationId) {
        List<RolePermissionDTO> rolePermissions = permissionCache.getRolePermissions(currentUser, organizationId);
        return PermissionUtils.getTabEnableConfig(currentUser, PermissionConstants.FOLLOW_RECORD_READ, rolePermissions);
    }

    public void checkReadPermission(String id, String orgId, String userId) {
        checkRelatedReadPermission(followUpRecordMapper.selectByPrimaryKey(id), orgId, userId,
                PermissionConstants.FOLLOW_RECORD_READ, FormKeyConstants.FOLLOW_RECORD);
    }
}
