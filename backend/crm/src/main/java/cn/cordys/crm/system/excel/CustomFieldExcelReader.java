package cn.cordys.crm.system.excel;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.dto.response.ImportResponse;
import cn.cordys.crm.system.excel.listener.CustomFieldCheckEventListener;
import cn.cordys.crm.system.excel.listener.CustomFieldImportEventListener;
import cn.cordys.crm.system.excel.listener.CustomFieldMergeCellEventListener;
import cn.cordys.excel.domain.ExcelErrData;
import cn.idev.excel.FastExcelFactory;
import cn.idev.excel.enums.CellExtraTypeEnum;
import cn.idev.excel.event.AnalysisEventListener;
import cn.idev.excel.metadata.CellExtra;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * 自定义字段预检和导入共用的首个工作表读取器。每个文件单独创建，避免跨请求复用合并行数据。
 */
public final class CustomFieldExcelReader {
    private final MultipartFile file;
    private final int headRows;
    private final CustomFieldMergeCellEventListener mergedCells;

    public CustomFieldExcelReader(MultipartFile file) {
        this(file, 1, null);
    }

    private CustomFieldExcelReader(MultipartFile file, int headRows, CustomFieldMergeCellEventListener mergedCells) {
        this.file = file;
        this.headRows = headRows;
        this.mergedCells = mergedCells;
    }

    /**
     * 在加载表单或校验池信息前检查文件参数。零字节文件仍由读取流程处理。
     */
    public static void requireFile(MultipartFile file) {
        if (file == null) {
            throw new GenericException(Translator.get("file_cannot_be_null"));
        }
    }

    /**
     * 预读合并区域及原始行。包含子表的模板即使只有一行表头也需要这一步。
     */
    public static CustomFieldExcelReader withMergedCells(MultipartFile file, boolean hasSubHead) throws IOException {
        var listener = new CustomFieldMergeCellEventListener();
        var reader = new CustomFieldExcelReader(file, hasSubHead ? 2 : 1, listener);
        reader.readRows(listener, CellExtraTypeEnum.MERGE);
        return reader;
    }

    public Map<Integer, List<CellExtra>> getMergeCellMap() {
        return mergedCells == null ? null : mergedCells.getMergeCellMap();
    }

    public Map<Integer, Map<Integer, String>> getMergeRowDataMap() {
        return mergedCells == null ? null : mergedCells.getMergeRowDataMap();
    }

    /**
     * 仅校验数据，表名由业务模块指定。预检统计通过校验的行数。
     */
    public ImportResponse check(List<BaseField> fields, String table, String fieldTable, String orgId,
            String importType) throws IOException {
        var listener = new CustomFieldCheckEventListener(fields, table, fieldTable, orgId,
                getMergeCellMap(), getMergeRowDataMap(), importType);
        readRows(listener);
        return result(listener.getErrList(), listener.getSuccess());
    }

    /**
     * 按监听器的批次写入，以实际导入条数计数。只有合同和价格表还需要在本次读取中接收合并事件。
     */
    public ImportResponse importData(CustomFieldImportEventListener<?> listener, CellExtraTypeEnum... extras)
            throws IOException {
        readRows(listener, extras);
        return result(listener.getErrList(), listener.getSuccessCount());
    }

    private void readRows(AnalysisEventListener<?> listener, CellExtraTypeEnum... extras) throws IOException {
        var reader = FastExcelFactory.read(file.getInputStream(), listener);
        for (CellExtraTypeEnum extra : extras) {
            reader.extraRead(extra);
        }
        reader.headRowNumber(headRows).ignoreEmptyRow(true).sheet().doRead();
    }

    private ImportResponse result(List<ExcelErrData> errors, int successCount) {
        return ImportResponse.builder()
                .errorMessages(errors)
                .successCount(successCount)
                .failCount(errors.size())
                .build();
    }
}
