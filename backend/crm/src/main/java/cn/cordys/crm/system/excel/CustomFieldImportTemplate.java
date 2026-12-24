package cn.cordys.crm.system.excel;

import cn.cordys.common.util.Translator;
import cn.cordys.crm.system.constants.SheetKey;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.excel.handler.CustomHeadColWidthStyleStrategy;
import cn.cordys.crm.system.excel.handler.CustomTemplateWriteHandler;
import cn.cordys.crm.system.service.ModuleFormService;
import cn.cordys.excel.utils.EasyExcelExporter;
import jakarta.servlet.http.HttpServletResponse;

import java.util.List;

/**
 * 自定义字段导入模板。公海和线索池排除负责人，启用多级表头去重的模块仅处理末级同名列。
 */
public enum CustomFieldImportTemplate {
    STANDARD,
    DISTINCT_HEADERS,
    WITHOUT_OWNER;

    /**
     * 按同一表单和组织的配置生成数据页与说明页。每次下载独立创建处理器，避免复用列索引和校验规则。
     */
    public void write(HttpServletResponse response, ModuleFormService forms, String formKey, String orgId,
            String fileName) {
        List<List<String>> heads = switch (this) {
        case STANDARD -> forms.getCustomImportHeadsNoRef(formKey, orgId);
        case DISTINCT_HEADERS -> EasyExcelExporter.processDuplicateLastLevelHeads(
                forms.getCustomImportHeadsNoRef(formKey, orgId));
        case WITHOUT_OWNER -> forms.getCustomImportHeadsNoRefAndOwner(formKey, orgId);
        };
        List<BaseField> fields = this == WITHOUT_OWNER
                ? forms.getAllCustomImportFieldsNoOwner(formKey, orgId)
                : forms.getAllCustomImportFields(formKey, orgId);
        new EasyExcelExporter().exportMultiSheetTplWithSharedHandler(response, heads, fileName,
                Translator.get(SheetKey.DATA), Translator.get(SheetKey.COMMENT),
                new CustomTemplateWriteHandler(fields), new CustomHeadColWidthStyleStrategy());
    }
}
