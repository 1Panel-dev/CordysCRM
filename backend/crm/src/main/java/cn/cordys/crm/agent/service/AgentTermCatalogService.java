package cn.cordys.crm.agent.service;

import cn.cordys.aspectj.annotation.OperationLog;
import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.aspectj.constants.LogType;
import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.aspectj.dto.LogContextInfo;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.service.BaseService;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.agent.domain.AgentTerm;
import cn.cordys.crm.agent.domain.AgentTermCatalog;
import cn.cordys.crm.agent.dto.AgentTermCatalogRequest;
import cn.cordys.crm.agent.dto.AgentTermCatalogResponse;
import cn.cordys.mybatis.BaseMapper;
import cn.cordys.mybatis.lambda.LambdaQueryWrapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@Transactional(rollbackFor = Exception.class)
public class AgentTermCatalogService extends BaseService {

    @Resource
    private BaseMapper<AgentTermCatalog> agentTermCatalogMapper;
    @Resource
    private BaseMapper<AgentTerm> agentTermMapper;

    public List<AgentTermCatalogResponse> list(String orgId) {
        LambdaQueryWrapper<AgentTermCatalog> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(AgentTermCatalog::getOrganizationId, orgId);
        List<AgentTermCatalog> catalogs = agentTermCatalogMapper.selectListByLambda(wrapper);
        if (CollectionUtils.isEmpty(catalogs)) {
            return Collections.emptyList();
        }

        List<String> catalogIds = catalogs.stream().map(AgentTermCatalog::getId).toList();
        Map<String, Long> termCountMap = countTermsByCatalog(catalogIds, orgId);

        List<AgentTermCatalogResponse> responses = new ArrayList<>(catalogs.size());
        for (AgentTermCatalog catalog : catalogs) {
            AgentTermCatalogResponse response = BeanUtils.copyBean(new AgentTermCatalogResponse(), catalog);
            response.setTermCount(termCountMap.getOrDefault(catalog.getId(), 0L));
            responses.add(response);
        }
        setCreateAndUpdateUserName(responses);
        return responses;
    }

    @OperationLog(module = LogModule.AGENT_TERM_CONFIG, type = LogType.ADD, operator = "{#currentUser}")
    public void add(AgentTermCatalogRequest request, String currentUser, String orgId) {
        checkNameUnique(request.getName(), orgId, null);
        AgentTermCatalog catalog = BeanUtils.copyBean(new AgentTermCatalog(), request);
        catalog.setId(IDGenerator.nextStr());
        catalog.setOrganizationId(orgId);
        catalog.setCreateUser(currentUser);
        catalog.setCreateTime(System.currentTimeMillis());
        catalog.setUpdateUser(currentUser);
        catalog.setUpdateTime(System.currentTimeMillis());
        agentTermCatalogMapper.insert(catalog);

        OperationLogContext.setContext(LogContextInfo.builder()
                .resourceId(catalog.getId())
                .resourceName(catalog.getName())
                .modifiedValue(catalog)
                .build());
    }

    @OperationLog(module = LogModule.AGENT_TERM_CONFIG, type = LogType.UPDATE, operator = "{#currentUser}")
    public void update(AgentTermCatalogRequest request, String currentUser, String orgId) {
        AgentTermCatalog catalog = getCatalog(request.getId(), orgId);
        AgentTermCatalog original = BeanUtils.copyBean(new AgentTermCatalog(), catalog);
        checkNameUnique(request.getName(), catalog.getOrganizationId(), request.getId());
        catalog.setName(request.getName());
        catalog.setUpdateUser(currentUser);
        catalog.setUpdateTime(System.currentTimeMillis());
        agentTermCatalogMapper.updateById(catalog);

        OperationLogContext.setContext(LogContextInfo.builder()
                .resourceId(catalog.getId())
                .resourceName(catalog.getName())
                .originalValue(original)
                .modifiedValue(catalog)
                .build());
    }

    @OperationLog(module = LogModule.AGENT_TERM_CONFIG, type = LogType.DELETE, resourceId = "{#id}")
    public void delete(String id, String orgId) {
        AgentTermCatalog catalog = getCatalog(id, orgId);
        LambdaQueryWrapper<AgentTerm> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(AgentTerm::getCatalogId, id);
        List<AgentTerm> terms = agentTermMapper.selectListByLambda(wrapper);
        if (CollectionUtils.isNotEmpty(terms)) {
            throw new GenericException(Translator.get("agent.term.catalog.resource.exists"));
        }
        agentTermCatalogMapper.delete(catalog);
        OperationLogContext.setResourceName(catalog.getName());
    }

    private void checkNameUnique(String name, String orgId, String excludeId) {
        LambdaQueryWrapper<AgentTermCatalog> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(AgentTermCatalog::getOrganizationId, orgId)
                .eq(AgentTermCatalog::getName, name);
        if (excludeId != null) {
            wrapper.nq(AgentTermCatalog::getId, excludeId);
        }
        List<AgentTermCatalog> duplicateCatalogs = agentTermCatalogMapper.selectListByLambda(wrapper);
        if (CollectionUtils.isNotEmpty(duplicateCatalogs)) {
            throw new GenericException(Translator.get("agent.term.catalog.duplicate"));
        }
    }

    private AgentTermCatalog getCatalog(String id, String orgId) {
        AgentTermCatalog catalog = agentTermCatalogMapper.selectByPrimaryKey(id);
        if (catalog == null || StringUtils.isBlank(orgId) || !orgId.equals(catalog.getOrganizationId())) {
            throw new GenericException(Translator.get("agent.term.catalog.not_exist"));
        }
        return catalog;
    }

    private Map<String, Long> countTermsByCatalog(List<String> catalogIds, String orgId) {
        if (catalogIds.isEmpty()) {
            return Collections.emptyMap();
        }
        LambdaQueryWrapper<AgentTerm> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(AgentTerm::getOrganizationId, orgId).in(AgentTerm::getCatalogId, catalogIds);
        List<AgentTerm> terms = agentTermMapper.selectListByLambda(wrapper);
        Map<String, Long> result = new HashMap<>();
        for (AgentTerm term : terms) {
            result.merge(term.getCatalogId(), 1L, Long::sum);
        }
        return result;
    }
}
