package cn.cordys.crm.system.excel;

import cn.cordys.common.util.Translator;
import cn.cordys.crm.system.constants.SheetKey;
import cn.cordys.crm.system.dto.field.InputField;
import cn.cordys.crm.system.service.ModuleFormService;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class CustomFieldImportTemplateTest {

    @ParameterizedTest
    @EnumSource(CustomFieldImportTemplate.class)
    void preservesTemplateColumnsAndInstructions(CustomFieldImportTemplate template) throws IOException {
        var forms = mock(ModuleFormService.class);
        var response = new MockHttpServletResponse();
        var field = new InputField();
        field.setName("名称");
        field.setType("INPUT");
        field.setReadable(true);
        when(forms.getCustomImportHeadsNoRef("form", "org"))
                .thenReturn(List.of(List.of("名称"), List.of("名称")));
        when(forms.getAllCustomImportFields("form", "org")).thenReturn(List.of(field, field));
        when(forms.getCustomImportHeadsNoRefAndOwner("form", "org"))
                .thenReturn(List.of(List.of("名称"), List.of("备注")));
        when(forms.getAllCustomImportFieldsNoOwner("form", "org")).thenReturn(List.of(field, field));
        try (var text = mockStatic(Translator.class)) {
            text.when(() -> Translator.get(SheetKey.DATA)).thenReturn("数据");
            text.when(() -> Translator.get(SheetKey.COMMENT)).thenReturn("说明");
            text.when(() -> Translator.get("sheet.instruction")).thenReturn("导入说明");
            template.write(response, forms, "form", "org", "template");
        }
        assertEquals("attachment;filename=template.xlsx", response.getHeader("Content-disposition"));
        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(response.getContentAsByteArray()))) {
            assertEquals(2, workbook.getNumberOfSheets());
            var header = workbook.getSheet("数据").getRow(0);
            assertEquals("名称", header.getCell(0).getStringCellValue());
            String secondColumn = switch (template) {
            case STANDARD -> "名称";
            case DISTINCT_HEADERS -> "名称\u00A0";
            case WITHOUT_OWNER -> "备注";
            };
            assertEquals(secondColumn, header.getCell(1).getStringCellValue());
            assertEquals("导入说明", workbook.getSheet("说明").getRow(0).getCell(0).getStringCellValue());
        }
    }
}
