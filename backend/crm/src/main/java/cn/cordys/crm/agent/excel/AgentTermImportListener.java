package cn.cordys.crm.agent.excel;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.agent.domain.AgentTerm;
import cn.cordys.excel.domain.ExcelErrData;
import cn.idev.excel.context.AnalysisContext;
import cn.idev.excel.event.AnalysisEventListener;
import lombok.Getter;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * 智能体术语导入监听器
 * 预检查不分配记录 ID，也不缓存整份文件的有效行。
 */
public class AgentTermImportListener extends AnalysisEventListener<AgentTermExcelRow> {

    private static final int MAX_FIELD_LENGTH = 255;

    private final String catalogId;
    private final String userId;
    private final String orgId;

    @Getter
    private final List<ExcelErrData> errList = new ArrayList<>();
    @Getter
    private final List<AgentTerm> terms = new ArrayList<>();
    @Getter
    private int successCount;

    public AgentTermImportListener(String catalogId, String userId, String orgId) {
        this.catalogId = catalogId;
        this.userId = userId;
        this.orgId = orgId;
    }

    private static String validate(AgentTermExcelRow row) {
        StringBuilder errors = new StringBuilder();
        if (StringUtils.isBlank(row.getStandardTerm())) {
            errors.append("标准术语").append(Translator.get("cannot_be_null")).append(';');
        }
        checkLength(errors, "标准术语", row.getStandardTerm());
        checkLength(errors, "同义词", row.getAlsoCalled());
        checkLength(errors, "禁用词", row.getAvoidThese());
        checkLength(errors, "使用场景", row.getUseCase());
        checkLength(errors, "系统映射", row.getSystemReference());
        return errors.toString();
    }

    private static void checkLength(StringBuilder errors, String label, String value) {
        if (StringUtils.length(value) > MAX_FIELD_LENGTH) {
            errors.append(label).append(Translator.getWithArgs("over.length", MAX_FIELD_LENGTH)).append(';');
        }
    }

    @Override
    public void invoke(AgentTermExcelRow row, AnalysisContext context) {
        String errMsg = validate(row);
        if (StringUtils.isNotBlank(errMsg)) {
            int rowIndex = context.readRowHolder().getRowIndex();
            errList.add(new ExcelErrData(rowIndex,
                    Translator.getWithArgs("row.error.tip", rowIndex + 1).concat(" " + errMsg)));
            return;
        }
        if (userId != null) {
            terms.add(toTerm(row));
        }
        successCount++;
    }

    @Override
    public void doAfterAllAnalysed(AnalysisContext context) {
        if (successCount == 0 && errList.isEmpty()) {
            throw new GenericException(Translator.get("import.data.cannot_be_null"));
        }
    }

    private AgentTerm toTerm(AgentTermExcelRow row) {
        long now = System.currentTimeMillis();
        AgentTerm term = new AgentTerm();
        term.setId(IDGenerator.nextStr());
        term.setCatalogId(catalogId);
        term.setStandardTerm(row.getStandardTerm());
        term.setAlsoCalled(row.getAlsoCalled());
        term.setAvoidThese(row.getAvoidThese());
        term.setUseCase(row.getUseCase());
        term.setSystemReference(row.getSystemReference());
        term.setEnable(true);
        term.setOrganizationId(orgId);
        term.setCreateUser(userId);
        term.setCreateTime(now);
        term.setUpdateUser(userId);
        term.setUpdateTime(now);
        return term;
    }
}
