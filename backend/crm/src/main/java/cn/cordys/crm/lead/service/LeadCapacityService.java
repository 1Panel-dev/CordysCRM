package cn.cordys.crm.lead.service;

import cn.cordys.aspectj.annotation.OperationLog;
import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.aspectj.constants.LogType;
import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.aspectj.dto.LogContextInfo;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.JSON;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.lead.domain.LeadCapacity;
import cn.cordys.crm.lead.dto.LeadCapacityDTO;
import cn.cordys.crm.lead.mapper.ExtLeadCapacityMapper;
import cn.cordys.crm.system.dto.request.CapacityAddRequest;
import cn.cordys.crm.system.dto.request.CapacityUpdateRequest;
import cn.cordys.crm.system.service.UserExtendService;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import jakarta.annotation.Resource;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
@Transactional(rollbackFor = Exception.class)
public class LeadCapacityService {

    @Resource
    private BaseMapper<LeadCapacity> leadCapacityMapper;
    @Resource
    private UserExtendService userExtendService;
    @Resource
    private ExtLeadCapacityMapper extLeadCapacityMapper;

    /**
     * 分页获取线索库容设置（按创建时间升序）
     */
    public List<LeadCapacityDTO> list(String currentOrgId) {
        LambdaQueryWrapper<LeadCapacity> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(LeadCapacity::getOrganizationId, currentOrgId)
                .orderByAsc(LeadCapacity::getCreateTime); // 直接数据库升序，避免内存排序

        List<LeadCapacity> capacities = leadCapacityMapper.selectListByLambda(wrapper);
        if (CollectionUtils.isEmpty(capacities)) {
            return new ArrayList<>();
        }

        // 转换DTO，注意 scopeId 可能为空的情况
        return capacities.stream().map(capacity -> {
            LeadCapacityDTO dto = new LeadCapacityDTO();
            dto.setId(capacity.getId());
            dto.setCapacity(capacity.getCapacity());
            List<String> scopeIds = JSON.parseArray(capacity.getScopeId(), String.class);
            dto.setMembers(
                    CollectionUtils.isEmpty(scopeIds) ? new ArrayList<>() : userExtendService.getScope(scopeIds));
            return dto;
        }).collect(Collectors.toList());
    }

    @OperationLog(module = LogModule.SYSTEM_MODULE, type = LogType.ADD)
    public void add(CapacityAddRequest request, String currentUserId, String currentOrgId) {
        // 仅查询当前组织下的库容，避免原 selectAll(null) 导致的全表扫描
        List<LeadCapacity> existingCapacities = getByOrgId(currentOrgId);
        List<String> existingScopeIds = flatMapScopeIds(existingCapacities);

        if (userExtendService.hasDuplicateScopeObj(request.getScopeIds(), existingScopeIds, currentOrgId)) {
            throw new GenericException(Translator.get("capacity.scope.duplicate"));
        }

        LeadCapacity capacity = new LeadCapacity();
        capacity.setId(IDGenerator.nextStr());
        capacity.setOrganizationId(currentOrgId);
        capacity.setCapacity(request.getCapacity());
        capacity.setScopeId(JSON.toJSONString(request.getScopeIds()));
        long now = System.currentTimeMillis();
        capacity.setCreateTime(now);
        capacity.setCreateUser(currentUserId);
        capacity.setUpdateTime(now);
        capacity.setUpdateUser(currentUserId);
        leadCapacityMapper.insert(capacity);

        OperationLogContext.setContext(LogContextInfo.builder()
                .modifiedValue(capacity)
                .resourceId(capacity.getId())
                .resourceName(Translator.get("module.clue.capacity.setting"))
                .build());
    }

    @OperationLog(module = LogModule.SYSTEM_MODULE, type = LogType.UPDATE)
    public void update(CapacityUpdateRequest request, String currentUserId, String currentOrgId) {
        LeadCapacity oldCapacity = leadCapacityMapper.selectByPrimaryKey(request.getId());
        if (oldCapacity == null) {
            throw new GenericException(Translator.get("capacity.not.exist"));
        }

        // 克隆原始值用于日志，避免后续修改导致原始值丢失
        LeadCapacity originalValue = new LeadCapacity();
        BeanUtils.copyProperties(oldCapacity, originalValue);

        // 查询除当前记录外，同组织下的其他库容
        List<LeadCapacity> otherCapacities = getByOrgIdExclude(currentOrgId, request.getId());
        List<String> otherScopeIds = flatMapScopeIds(otherCapacities);

        if (userExtendService.hasDuplicateScopeObj(request.getScopeIds(), otherScopeIds, currentOrgId)) {
            throw new GenericException(Translator.get("capacity.scope.duplicate"));
        }

        oldCapacity.setScopeId(JSON.toJSONString(request.getScopeIds()));
        oldCapacity.setCapacity(request.getCapacity());
        oldCapacity.setUpdateTime(System.currentTimeMillis());
        oldCapacity.setUpdateUser(currentUserId);
        extLeadCapacityMapper.updateCapacity(oldCapacity);

        // 重新查询作为修改后的值
        LeadCapacity modifiedValue = leadCapacityMapper.selectByPrimaryKey(request.getId());
        OperationLogContext.setContext(
                LogContextInfo.builder()
                        .resourceId(request.getId())
                        .resourceName(Translator.get("module.clue.capacity.setting"))
                        .originalValue(originalValue)
                        .modifiedValue(modifiedValue)
                        .build());
    }

    @OperationLog(module = LogModule.SYSTEM_MODULE, type = LogType.DELETE, resourceId = "{#id}")
    public void delete(String id) {
        leadCapacityMapper.deleteByPrimaryKey(id);
        OperationLogContext.setResourceName(Translator.get("module.clue.capacity.setting"));
    }

    private List<LeadCapacity> getByOrgId(String orgId) {
        LambdaQueryWrapper<LeadCapacity> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(LeadCapacity::getOrganizationId, orgId);
        return leadCapacityMapper.selectListByLambda(wrapper);
    }

    private List<LeadCapacity> getByOrgIdExclude(String orgId, String excludeId) {
        LambdaQueryWrapper<LeadCapacity> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(LeadCapacity::getOrganizationId, orgId)
                .nq(LeadCapacity::getId, excludeId);
        return leadCapacityMapper.selectListByLambda(wrapper);
    }

    /**
     * 将所有库容记录中的 scopeId 平铺为字符串列表，且过滤 null 元素
     */
    private List<String> flatMapScopeIds(List<LeadCapacity> capacities) {
        if (CollectionUtils.isEmpty(capacities)) {
            return new ArrayList<>();
        }
        return capacities.stream()
                .flatMap(c -> {
                    List<String> ids = JSON.parseArray(c.getScopeId(), String.class);
                    return ids != null ? ids.stream() : Stream.empty();
                })
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
    }
}
