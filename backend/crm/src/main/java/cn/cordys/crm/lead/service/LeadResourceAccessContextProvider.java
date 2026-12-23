package cn.cordys.crm.lead.service;

import cn.cordys.common.constants.FormKey;
import cn.cordys.common.permission.ResourceAccessContext;
import cn.cordys.common.permission.ResourceAccessContextProvider;
import cn.cordys.crm.lead.domain.Lead;
import cn.cordys.mybatis.BaseMapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Component
public class LeadResourceAccessContextProvider implements ResourceAccessContextProvider {

    @Resource
    private BaseMapper<Lead> leadMapper;

    @Override
    public String getFormType() {
        return FormKey.CLUE.getKey();
    }

    @Override
    public ResourceAccessContext getAccessContext(String resourceId, String orgId) {
        Lead lead = leadMapper.selectByPrimaryKey(resourceId);
        if (lead == null || orgId == null || !orgId.equals(lead.getOrganizationId())) {
            return null;
        }
        ResourceAccessContext context = new ResourceAccessContext();
        context.setOwnerId(lead.getOwner());
        context.setApprovalStatus(lead.getApprovalStatus());
        return context;
    }

    @Override
    public Map<String, String> batchGetOwnerIds(List<String> resourceIds, String orgId) {
        if (resourceIds == null || resourceIds.isEmpty()) {
            return Map.of();
        }
        return leadMapper.selectByIds(resourceIds).stream()
                .filter(lead -> orgId != null && orgId.equals(lead.getOrganizationId()))
                .filter(lead -> lead.getOwner() != null)
                .collect(Collectors.toMap(Lead::getId, Lead::getOwner, (a, b) -> a));
    }
}
