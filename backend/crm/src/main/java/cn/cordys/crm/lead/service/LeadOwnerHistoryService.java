package cn.cordys.crm.lead.service;

import cn.cordys.common.constants.FormKey;
import cn.cordys.common.constants.PermissionConstants;
import cn.cordys.common.dto.UserDeptDTO;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.permission.ResourcePermissionService;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.service.BaseService;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.crm.lead.domain.Lead;
import cn.cordys.crm.lead.domain.LeadOwner;
import cn.cordys.crm.lead.dto.request.LeadBatchTransferRequest;
import cn.cordys.crm.lead.dto.response.LeadOwnerListResponse;
import cn.cordys.crm.lead.mapper.ExtLeadOwnerMapper;
import cn.cordys.crm.system.constants.DictModule;
import cn.cordys.crm.system.domain.Dict;
import cn.cordys.crm.system.domain.DictConfig;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import jakarta.annotation.Resource;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 维护线索负责人历史，按当前记录归属校验读取范围。
 */
@Service
@Transactional(rollbackFor = Exception.class)
public class LeadOwnerHistoryService {
    @Resource
    private BaseMapper<LeadOwner> leadOwnerMapper;
    @Resource
    private BaseService baseService;
    @Resource
    private ExtLeadOwnerMapper extLeadOwnerMapper;
    @Resource
    private BaseMapper<DictConfig> dictConfigMapper;
    @Resource
    private BaseMapper<Dict> dictMapper;
    @Resource
    private BaseMapper<Lead> leadMapper;
    @Lazy
    @Resource
    private PoolLeadService poolLeadService;
    @Lazy
    @Resource
    private ResourcePermissionService resourcePermissionService;

    /**
     * 按线索详情权限查询历史。记录不存在或不属于当前组织时，保持空列表语义。
     */
    public List<LeadOwnerListResponse> list(String leadId, String userId, String orgId) {
        Lead lead = leadMapper.selectByPrimaryKey(leadId);
        if (lead == null || StringUtils.isAnyBlank(userId, orgId) || !orgId.equals(lead.getOrganizationId())) {
            return List.of();
        }
        if (Boolean.TRUE.equals(lead.getInSharedPool())) {
            if (StringUtils.isBlank(lead.getPoolId())) {
                throw new GenericException(CrmHttpResultCode.FORBIDDEN);
            }
            if (!resourcePermissionService.hasApprovalViewPermission(leadId, userId, orgId,
                    FormKey.CLUE.getKey())) {
                resourcePermissionService.checkPermission(PermissionConstants.LEAD_MANAGEMENT_POOL_READ);
                poolLeadService.checkPoolMember(lead.getPoolId(), userId, orgId);
            }
        } else {
            resourcePermissionService.checkResourcePermission(PermissionConstants.LEAD_MANAGEMENT_READ,
                    leadId, FormKey.CLUE.getKey(), userId, orgId);
        }

        LambdaQueryWrapper<LeadOwner> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(LeadOwner::getClueId, leadId);
        wrapper.orderByDesc(LeadOwner::getEndTime);
        List<LeadOwner> owners = leadOwnerMapper.selectListByLambda(wrapper);
        return buildListData(orgId, owners);
    }

    private List<LeadOwnerListResponse> buildListData(String orgId, List<LeadOwner> owners) {
        if (CollectionUtils.isEmpty(owners)) {
            return List.of();
        }
        Set<String> userIds = new HashSet<>();
        Set<String> ownerIds = new HashSet<>();
        Set<String> reasonIds = new HashSet<>();

        for (LeadOwner owner : owners) {
            userIds.add(owner.getOwner());
            userIds.add(owner.getOperator());
            ownerIds.add(owner.getOwner());
            reasonIds.add(owner.getReasonId());
        }

        LambdaQueryWrapper<DictConfig> configLambdaQueryWrapper = new LambdaQueryWrapper<>();
        configLambdaQueryWrapper.eq(DictConfig::getModule, DictModule.CLUE_POOL_RS.name())
                .eq(DictConfig::getOrganizationId, orgId);
        List<DictConfig> configs = dictConfigMapper.selectListByLambda(configLambdaQueryWrapper);
        boolean showReason = CollectionUtils.isNotEmpty(configs) && configs.getFirst().getEnabled();

        Map<String, UserDeptDTO> userDeptMap = baseService.getUserDeptMapByUserIds(new ArrayList<>(ownerIds), orgId);

        Map<String, String> userNameMap = baseService.getUserNameMap(userIds);

        List<Dict> dictList = dictMapper.selectByIds(new ArrayList<>(reasonIds));
        Map<String, String> dictNameMap = dictList.stream().collect(Collectors.toMap(Dict::getId, Dict::getName));

        return owners
                .stream()
                .map(item -> {
                    LeadOwnerListResponse leadOwner = BeanUtils.copyBean(new LeadOwnerListResponse(), item);
                    UserDeptDTO userDeptDTO = userDeptMap.get(leadOwner.getOwner());
                    if (userDeptDTO != null) {
                        leadOwner.setDepartmentId(userDeptDTO.getDeptId());
                        leadOwner.setDepartmentName(userDeptDTO.getDeptName());
                    }
                    if (!showReason) {
                        leadOwner.setReasonId(null);
                        leadOwner.setReasonName(null);
                    } else {
                        leadOwner.setReasonName(dictNameMap.get(leadOwner.getReasonId()));
                    }
                    leadOwner.setOwnerName(userNameMap.get(leadOwner.getOwner()));
                    leadOwner.setOperatorName(userNameMap.get(leadOwner.getOperator()));
                    return leadOwner;
                }).toList();
    }

    public LeadOwner add(Lead lead, String userId, Boolean addReason) {
        LeadOwner leadOwner = new LeadOwner();
        leadOwner.setOwner(lead.getOwner());
        leadOwner.setOperator(userId);
        leadOwner.setClueId(lead.getId());
        leadOwner.setCollectionTime(lead.getCollectionTime());
        leadOwner.setEndTime(System.currentTimeMillis());
        leadOwner.setId(IDGenerator.nextStr());
        if (addReason && StringUtils.isNotBlank(lead.getReasonId())
                && !Strings.CS.equals(lead.getReasonId(), "system")) {
            leadOwner.setReasonId(lead.getReasonId());
        }
        leadOwnerMapper.insert(leadOwner);
        return leadOwner;
    }

    public void batchAdd(LeadBatchTransferRequest transferRequest, String userId) {
        extLeadOwnerMapper.batchAdd(transferRequest, userId);
    }

    /**
     * 删除转移写入的那条负责人变更记录
     * <p>
     * 转移时 batchAdd 会抄下转移前的负责人与领取时间写一条记录, 这两个值也正好在编辑前快照里,
     * 因此按它们定位就能精确命中这次转移写入的那条; 取最新一条是为了不误删同一负责人历史上更早的记录。
     *
     * @param leadId         线索ID
     * @param owner          转移前的负责人
     * @param collectionTime 转移前的领取时间
     */
    public void deleteTransferHistory(String leadId, String owner, Long collectionTime) {
        extLeadOwnerMapper.deleteTransferHistory(leadId, owner, collectionTime);
    }

    public void deleteByLeadIds(List<String> leadIds) {
        LambdaQueryWrapper<LeadOwner> wrapper = new LambdaQueryWrapper<>();
        wrapper.in(LeadOwner::getClueId, leadIds);
        leadOwnerMapper.deleteByLambda(wrapper);
    }
}
