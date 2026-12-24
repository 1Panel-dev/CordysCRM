package cn.cordys.crm.system.excel;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.mapper.CommonMapper;
import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.util.CommonBeanFactory;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.base.TestUidGenerators;
import cn.cordys.crm.contract.domain.Contract;
import cn.cordys.crm.system.constants.ImportType;
import cn.cordys.crm.system.excel.listener.CustomFieldImportEventListener;
import cn.idev.excel.enums.CellExtraTypeEnum;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class CustomFieldExcelReaderTest {

    @Test
    void distinguishesMissingFileFromEmptyUpload() {
        try (var messages = mockStatic(Translator.class)) {
            messages.when(() -> Translator.get("file_cannot_be_null")).thenReturn("文件不能为空");
            var error = assertThrows(GenericException.class, () -> CustomFieldExcelReader.requireFile(null));
            assertEquals("文件不能为空", error.getMessage());
            CustomFieldExcelReader.requireFile(new MockMultipartFile("file", new byte[0]));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void countsValidRowsSeparatelyFromImportedMergedRecords(boolean subHead) throws IOException {
        var reader = CustomFieldExcelReader.withMergedCells(workbook(subHead, true), subHead);
        int first = subHead ? 2 : 1;
        assertEquals(2, reader.getMergeCellMap().size());
        assertEquals("A", reader.getMergeRowDataMap().get(first + 1).get(0));
        var saved = new ArrayList<Contract>();
        try (var beans = mockStatic(CommonBeanFactory.class); var ids = TestUidGenerators.mockIds(beans)) {
            ids.when(IDGenerator::nextStr).thenReturn("1", "2", "3");
            var check = reader.check(List.of(), "contract", "contract_field", "org", ImportType.ADD.name());
            assertEquals(2, check.getSuccessCount());
            assertEquals(0, check.getFailCount());

            var listener = new CustomFieldImportEventListener<>(List.of(), Contract.class, "org", "user",
                    "contract_field", "contract_field_blob", (rows, fields, blobs) -> saved.addAll(rows), 10,
                    reader.getMergeCellMap(), reader.getMergeRowDataMap(), ImportType.ADD.name());
            var result = subHead ? reader.importData(listener, CellExtraTypeEnum.MERGE) : reader.importData(listener);
            assertEquals(1, result.getSuccessCount());
            assertEquals(1, saved.size());
            assertEquals("org", saved.getFirst().getOrganizationId());
            assertEquals(List.of(), result.getErrorMessages());
        }
    }

    @Test
    void simpleUpdateReportsMissingRecordAndIgnoresEmptyRowsAndOtherSheets() throws IOException {
        var reader = new CustomFieldExcelReader(workbook(false, false));
        assertNull(reader.getMergeCellMap());
        assertNull(reader.getMergeRowDataMap());
        var mapper = mock(CommonMapper.class);
        when(mapper.checkIdCount("A", "contract")).thenReturn(1);
        try (var beans = mockStatic(CommonBeanFactory.class); var messages = mockStatic(Translator.class)) {
            beans.when(() -> CommonBeanFactory.getBean(CommonMapper.class)).thenReturn(mapper);
            messages.when(() -> Translator.getWithArgs("row.error.tip", 3)).thenReturn("第 3 行");
            var result = reader.check(List.of(), "contract", "contract_field", "org", ImportType.UPDATE.name());
            assertEquals(1, result.getSuccessCount());
            assertEquals(1, result.getFailCount());
            assertEquals(1, result.getErrorMessages().size());
        }
    }

    private MockMultipartFile workbook(boolean subHead, boolean merge) throws IOException {
        try (var workbook = new XSSFWorkbook(); var data = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("数据");
            int first = subHead ? 2 : 1;
            for (int i = 0; i < first; i++) {
                var head = sheet.createRow(i);
                head.createCell(0).setCellValue("唯一ID");
                head.createCell(1).setCellValue("明细");
            }
            sheet.createRow(first).createCell(0).setCellValue("A");
            sheet.createRow(first + 1).createCell(1).setCellValue("明细行");
            if (merge) {
                sheet.addMergedRegion(new CellRangeAddress(first, first + 1, 0, 0));
            } else {
                sheet.getRow(first + 1).createCell(0).setCellValue("missing");
            }
            sheet.createRow(first + 2);
            workbook.createSheet("导入说明").createRow(0).createCell(0).setCellValue("说明");
            workbook.write(data);
            return new MockMultipartFile("file", "data.xlsx", null, data.toByteArray());
        }
    }
}
