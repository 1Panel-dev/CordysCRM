package cn.cordys.crm.agent.service;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.pager.PageUtils;
import cn.cordys.common.pager.Pager;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.agent.constants.TermDiscoverySource;
import cn.cordys.crm.agent.domain.AgentTermDiscovery;
import cn.cordys.crm.agent.dto.AgentTermDiscoveryAdoptRequest;
import cn.cordys.crm.agent.dto.AgentTermDiscoveryBatchSaveRequest;
import cn.cordys.crm.agent.dto.AgentTermDiscoveryQueryRequest;
import cn.cordys.crm.agent.dto.AgentTermDiscoveryResponse;
import cn.cordys.crm.agent.dto.AgentTermRequest;
import cn.cordys.crm.agent.mapper.ExtAgentTermDiscoveryMapper;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import jakarta.annotation.Resource;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Transactional(rollbackFor = Exception.class)
public class AgentTermDiscoveryService {

    @Resource
    private BaseMapper<AgentTermDiscovery> agentTermDiscoveryMapper;
    @Resource
    private ExtAgentTermDiscoveryMapper extAgentTermDiscoveryMapper;
    @Resource
    private AgentTermService agentTermService;

    private static void requireOrganization(String orgId) {
        if (StringUtils.isBlank(orgId)) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
    }

    public Pager<List<AgentTermDiscoveryResponse>> page(AgentTermDiscoveryQueryRequest request, String orgId) {
        requireOrganization(orgId);
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        List<AgentTermDiscovery> discoveries = extAgentTermDiscoveryMapper.list(request, orgId);
        List<AgentTermDiscoveryResponse> responses = toResponses(discoveries);
        return PageUtils.setPageInfo(page, responses);
    }

    /**
     * 批量入库发现的术语（按 freeTerm 去重并跳过已存在的），返回实际保存条数。
     */
    public int batchSave(AgentTermDiscoveryBatchSaveRequest request, String orgId) {
        requireOrganization(orgId);
        List<AgentTermDiscoveryBatchSaveRequest.DiscoveryItem> items = request.getDiscoveries();

        // 按 freeTerm 去重
        Set<String> seen = new HashSet<>();
        List<AgentTermDiscoveryBatchSaveRequest.DiscoveryItem> distinctItems = new ArrayList<>(items.size());
        for (AgentTermDiscoveryBatchSaveRequest.DiscoveryItem item : items) {
            if (item != null && StringUtils.isNotBlank(item.getFreeTerm()) && seen.add(item.getFreeTerm())) {
                distinctItems.add(item);
            }
        }
        if (CollectionUtils.isEmpty(distinctItems)) {
            return 0;
        }

        List<String> freeTerms = distinctItems.stream()
                .map(AgentTermDiscoveryBatchSaveRequest.DiscoveryItem::getFreeTerm)
                .toList();
        LambdaQueryWrapper<AgentTermDiscovery> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(AgentTermDiscovery::getOrganizationId, orgId);
        wrapper.in(AgentTermDiscovery::getFreeTerm, freeTerms);
        Set<String> existing = agentTermDiscoveryMapper.selectListByLambda(wrapper).stream()
                .map(AgentTermDiscovery::getFreeTerm)
                .collect(Collectors.toSet());

        List<AgentTermDiscovery> saveTerms = new ArrayList<>(distinctItems.size());
        long now = System.currentTimeMillis();
        for (AgentTermDiscoveryBatchSaveRequest.DiscoveryItem item : distinctItems) {
            if (existing.contains(item.getFreeTerm())) {
                continue;
            }
            AgentTermDiscovery discovery = BeanUtils.copyBean(new AgentTermDiscovery(), item);
            discovery.setId(IDGenerator.nextStr());
            discovery.setOrganizationId(orgId);
            discovery.setCreateTime(now);
            discovery.setSource(TermDiscoverySource.USER_CHAT.name());
            saveTerms.add(discovery);
        }
        if (CollectionUtils.isEmpty(saveTerms)) {
            return 0;
        }

        agentTermDiscoveryMapper.batchInsert(saveTerms);
        return saveTerms.size();
    }

    /**
     * 采纳：迁移到 agent_term 后删除发现记录。
     */
    public void adopt(AgentTermDiscoveryAdoptRequest request, String currentUser, String orgId) {
        requireOrganization(orgId);
        // 与忽略共用同一行锁，避免并发采纳两次，或在记录被忽略后仍生成标准术语。
        String freeTerm = extAgentTermDiscoveryMapper.lockFreeTerm(request.getId(), orgId);
        if (freeTerm == null) {
            throw new GenericException(Translator.get("agent.term.discovery.not_exist"));
        }
        AgentTermRequest termRequest = new AgentTermRequest();
        termRequest.setCatalogId(request.getCatalogId());
        termRequest.setStandardTerm(StringUtils.defaultIfBlank(request.getStandardTerm(), freeTerm));
        termRequest.setAlsoCalled(request.getAlsoCalled());
        termRequest.setAvoidThese(request.getAvoidThese());
        termRequest.setUseCase(request.getUseCase());
        termRequest.setSystemReference(request.getSystemReference());
        termRequest.setEnable(request.getEnable());
        agentTermService.add(termRequest, currentUser, orgId);
        ignore(request.getId(), orgId);
    }

    /**
     * 忽略：仅删除当前组织的发现记录，跨组织或未归属记录都视为不存在。
     */
    public void ignore(String id, String orgId) {
        requireOrganization(orgId);
        if (extAgentTermDiscoveryMapper.delete(id, orgId) != 1) {
            throw new GenericException(Translator.get("agent.term.discovery.not_exist"));
        }
    }

    private List<AgentTermDiscoveryResponse> toResponses(List<AgentTermDiscovery> discoveries) {
        if (discoveries.isEmpty()) {
            return Collections.emptyList();
        }
        List<AgentTermDiscoveryResponse> responses = new ArrayList<>(discoveries.size());
        for (AgentTermDiscovery discovery : discoveries) {
            responses.add(BeanUtils.copyBean(new AgentTermDiscoveryResponse(), discovery));
        }
        return responses;
    }
}
