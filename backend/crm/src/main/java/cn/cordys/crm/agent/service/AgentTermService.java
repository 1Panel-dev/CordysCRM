package cn.cordys.crm.agent.service;

import cn.cordys.aspectj.annotation.OperationLog;
import cn.cordys.aspectj.constants.LogModule;
import cn.cordys.aspectj.constants.LogType;
import cn.cordys.aspectj.context.OperationLogContext;
import cn.cordys.aspectj.dto.LogContextInfo;
import cn.cordys.common.exception.GenericException;
import cn.cordys.common.pager.PageUtils;
import cn.cordys.common.pager.Pager;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.service.BaseService;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.BeanUtils;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.agent.domain.AgentTerm;
import cn.cordys.crm.agent.domain.AgentTermCatalog;
import cn.cordys.crm.agent.dto.AgentTermQueryRequest;
import cn.cordys.crm.agent.dto.AgentTermRequest;
import cn.cordys.crm.agent.dto.AgentTermResponse;
import cn.cordys.crm.agent.excel.AgentTermExcelRow;
import cn.cordys.crm.agent.excel.AgentTermImportListener;
import cn.cordys.crm.agent.excel.AgentTermTemplateWriteHandler;
import cn.cordys.crm.agent.mapper.ExtAgentTermMapper;
import cn.cordys.crm.system.dto.response.ImportResponse;
import cn.cordys.excel.utils.EasyExcelExporter;
import cn.cordys.mybatis.BaseMapper;
import cn.idev.excel.FastExcelFactory;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@Transactional(rollbackFor = Exception.class)
public class AgentTermService extends BaseService {

    @Resource
    private BaseMapper<AgentTerm> agentTermMapper;
    @Resource
    private BaseMapper<AgentTermCatalog> agentTermCatalogMapper;
    @Resource
    private ExtAgentTermMapper extAgentTermMapper;

    public Pager<List<AgentTermResponse>> page(AgentTermQueryRequest request, String orgId) {
        Page<Object> page = PageHelper.startPage(request.getCurrent(), request.getPageSize());
        List<AgentTerm> terms = extAgentTermMapper.list(request, orgId);
        List<AgentTermResponse> responses = toResponses(terms, orgId);
        return PageUtils.setPageInfo(page, responses);
    }

    @OperationLog(module = LogModule.AGENT_TERM_CONFIG, type = LogType.ADD, operator = "{#currentUser}")
    public void add(AgentTermRequest request, String currentUser, String orgId) {
        checkCatalog(request.getCatalogId(), orgId);
        AgentTerm term = BeanUtils.copyBean(new AgentTerm(), request);
        term.setId(IDGenerator.nextStr());
        term.setEnable(Boolean.TRUE.equals(request.getEnable()));
        term.setOrganizationId(orgId);
        term.setCreateUser(currentUser);
        term.setCreateTime(System.currentTimeMillis());
        term.setUpdateUser(currentUser);
        term.setUpdateTime(System.currentTimeMillis());
        agentTermMapper.insert(term);

        OperationLogContext.setContext(LogContextInfo.builder()
                .resourceId(term.getId())
                .resourceName(term.getStandardTerm())
                .modifiedValue(term)
                .build());
    }

    @OperationLog(module = LogModule.AGENT_TERM_CONFIG, type = LogType.UPDATE, operator = "{#currentUser}")
    public void update(AgentTermRequest request, String currentUser, String orgId) {
        AgentTerm term = get(request.getId(), orgId);
        AgentTerm original = BeanUtils.copyBean(new AgentTerm(), term);
        checkCatalog(request.getCatalogId(), orgId);
        term.setCatalogId(request.getCatalogId());
        term.setStandardTerm(request.getStandardTerm());
        term.setAlsoCalled(request.getAlsoCalled());
        term.setAvoidThese(request.getAvoidThese());
        term.setUseCase(request.getUseCase());
        term.setSystemReference(request.getSystemReference());
        term.setEnable(Boolean.TRUE.equals(request.getEnable()));
        term.setUpdateUser(currentUser);
        term.setUpdateTime(System.currentTimeMillis());
        agentTermMapper.updateById(term);

        OperationLogContext.setContext(LogContextInfo.builder()
                .resourceId(term.getId())
                .resourceName(term.getStandardTerm())
                .originalValue(original)
                .modifiedValue(term)
                .build());
    }

    @OperationLog(module = LogModule.AGENT_TERM_CONFIG, type = LogType.DELETE, resourceId = "{#id}")
    public void delete(String id, String orgId) {
        AgentTerm term = get(id, orgId);
        agentTermMapper.delete(term);
        OperationLogContext.setResourceName(term.getStandardTerm());
    }

    @OperationLog(module = LogModule.AGENT_TERM_CONFIG, type = LogType.UPDATE, operator = "{#currentUser}")
    public void setEnabled(String id, boolean enable, String currentUser, String orgId) {
        AgentTerm term = get(id, orgId);
        if (term.isEnable() == enable) {
            return;
        }
        if (extAgentTermMapper.updateEnabled(id, orgId, enable, currentUser, System.currentTimeMillis()) == 0) {
            return;
        }
        OperationLogContext.setContext(LogContextInfo.builder()
                .resourceId(term.getId())
                .resourceName(term.getStandardTerm())
                .originalValue(Map.of("enable", !enable))
                .modifiedValue(Map.of("enable", enable))
                .build());
    }

    /**
     * 下载术语导入模板。
     */
    public void downloadImportTemplate(HttpServletResponse response) {
        new EasyExcelExporter().exportByCustomWriteHandler(response,
                AgentTermExcelRow.getHeads(),
                new ArrayList<>(),
                Translator.get("agent.term.import_tpl.name"),
                Translator.get("sheet.data"),
                new AgentTermTemplateWriteHandler());
    }

    /**
     * 导入预检查，仅校验不落库。
     */
    public ImportResponse importPreCheck(MultipartFile file, String catalogId, String orgId) {
        return buildImportResponse(readTerms(file, catalogId, null, orgId));
    }

    /**
     * 实际导入。
     */
    @OperationLog(module = LogModule.AGENT_TERM_CONFIG, type = LogType.ADD, operator = "{#currentUser}")
    public ImportResponse importTerms(MultipartFile file, String catalogId, String currentUser, String orgId) {
        if (StringUtils.isBlank(currentUser)) {
            throw new GenericException(CrmHttpResultCode.FORBIDDEN);
        }
        var listener = readTerms(file, catalogId, currentUser, orgId);
        List<AgentTerm> terms = listener.getTerms();
        if (!terms.isEmpty()) {
            agentTermMapper.batchInsert(terms);
            OperationLogContext.setContext(LogContextInfo.builder()
                    .resourceId(catalogId)
                    .resourceName("术语导入 " + terms.size() + " 条")
                    .modifiedValue(Map.of("count", terms.size()))
                    .build());
        }
        return buildImportResponse(listener);
    }

    private AgentTermImportListener readTerms(MultipartFile file, String catalogId, String currentUser, String orgId) {
        if (file == null) {
            throw new GenericException(Translator.get("file_cannot_be_null"));
        }
        checkCatalog(catalogId, orgId);
        var listener = new AgentTermImportListener(catalogId, currentUser, orgId);
        try (var input = file.getInputStream()) {
            FastExcelFactory.read(input, AgentTermExcelRow.class, listener)
                    .autoCloseStream(false)
                    .headRowNumber(1)
                    .ignoreEmptyRow(true)
                    .sheet()
                    .doRead();
            return listener;
        } catch (GenericException e) {
            throw e;
        } catch (Exception e) {
            log.atWarn().addArgument(() -> e.getClass().getSimpleName()).log("术语导入失败，异常类型={}");
            throw new GenericException(Translator.get("check_import_excel_error"));
        }
    }

    private ImportResponse buildImportResponse(AgentTermImportListener listener) {
        return ImportResponse.builder()
                .errorMessages(listener.getErrList())
                .successCount(listener.getSuccessCount())
                .failCount(listener.getErrList().size())
                .build();
    }

    public AgentTerm get(String id, String orgId) {
        AgentTerm term = agentTermMapper.selectByPrimaryKey(id);
        if (term == null || StringUtils.isBlank(orgId) || !orgId.equals(term.getOrganizationId())) {
            throw new GenericException(Translator.get("agent.term.not_exist"));
        }
        return term;
    }

    private void checkCatalog(String catalogId, String orgId) {
        AgentTermCatalog catalog = agentTermCatalogMapper.selectByPrimaryKey(catalogId);
        if (catalog == null || StringUtils.isBlank(orgId) || !orgId.equals(catalog.getOrganizationId())) {
            throw new GenericException(Translator.get("agent.term.catalog.not_exist"));
        }
    }

    private List<AgentTermResponse> toResponses(List<AgentTerm> terms, String orgId) {
        if (terms.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> catalogIds = terms.stream().map(AgentTerm::getCatalogId).distinct().toList();
        Map<String, String> catalogNameMap = new HashMap<>();
        for (AgentTermCatalog catalog : agentTermCatalogMapper.selectByIds(catalogIds)) {
            if (orgId.equals(catalog.getOrganizationId())) {
                catalogNameMap.put(catalog.getId(), catalog.getName());
            }
        }
        List<AgentTermResponse> responses = new ArrayList<>(terms.size());
        for (AgentTerm term : terms) {
            AgentTermResponse response = BeanUtils.copyBean(new AgentTermResponse(), term);
            response.setCatalogName(catalogNameMap.get(term.getCatalogId()));
            responses.add(response);
        }
        setCreateAndUpdateUserName(responses);
        return responses;
    }
}
