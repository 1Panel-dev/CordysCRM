package cn.cordys.crm.system.excel.handler;

import cn.cordys.common.resolver.field.DateTimeResolver;
import cn.cordys.common.resolver.field.LocationResolver;
import cn.cordys.common.resolver.field.NumberResolver;
import cn.cordys.common.util.JSON;
import cn.cordys.common.util.Translator;
import cn.cordys.crm.system.constants.FieldType;
import cn.cordys.crm.system.constants.SheetKey;
import cn.cordys.crm.system.dto.field.DateTimeField;
import cn.cordys.crm.system.dto.field.InputField;
import cn.cordys.crm.system.dto.field.InputNumberField;
import cn.cordys.crm.system.dto.field.LocationField;
import cn.cordys.crm.system.dto.field.base.BaseField;
import cn.cordys.crm.system.dto.field.base.HasOption;
import cn.cordys.crm.system.dto.field.base.OptionProp;
import cn.cordys.crm.system.dto.field.base.SubField;
import cn.idev.excel.metadata.Head;
import cn.idev.excel.metadata.data.WriteCellData;
import cn.idev.excel.util.BooleanUtils;
import cn.idev.excel.write.handler.CellWriteHandler;
import cn.idev.excel.write.handler.RowWriteHandler;
import cn.idev.excel.write.handler.SheetWriteHandler;
import cn.idev.excel.write.handler.context.RowWriteHandlerContext;
import cn.idev.excel.write.metadata.holder.WriteSheetHolder;
import cn.idev.excel.write.metadata.holder.WriteTableHolder;
import cn.idev.excel.write.metadata.holder.WriteWorkbookHolder;
import cn.idev.excel.write.metadata.style.WriteCellStyle;
import cn.idev.excel.write.metadata.style.WriteFont;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Comment;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.DataValidationConstraint;
import org.apache.poi.ss.usermodel.DataValidationHelper;
import org.apache.poi.ss.usermodel.Drawing;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.usermodel.XSSFClientAnchor;
import org.apache.poi.xssf.usermodel.XSSFRichTextString;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 自定义模板处理器
 *
 * @author song-cc-rock
 */
public class CustomTemplateWriteHandler implements RowWriteHandler, SheetWriteHandler, CellWriteHandler {

    private final Map<BaseField, Integer> fieldIndexMap = new HashMap<>();
    private final List<String> requires = new ArrayList<>();
    private final List<String> uniques = new ArrayList<>();
    private final List<String> multiples = new ArrayList<>();
    private final Map<Integer, List<String>> validationOptionMap = new HashMap<>();
    private final int totalColumns;
    private boolean hasReferenceColumns;
    private Sheet mainSheet;
    private Drawing<?> drawingPatriarch;
    /**
     * 多级表格需要记录偏移位置
     */
    private final List<Integer> downOffSet = new ArrayList<>();
    private final List<String> centerCells = new ArrayList<>();

    public static final int MAX_DROPDOWN_LENGTH = 255;

    public CustomTemplateWriteHandler(List<BaseField> fields) {
        int index = 0;
        List<BaseField> importFields = fields.stream()
                .filter(f -> StringUtils.isEmpty(f.getResourceFieldId()) && f.canImport(f)).toList();
        for (BaseField field : importFields) {
            if (field instanceof SubField subField && CollectionUtils.isNotEmpty(subField.getSubFields())) {
                for (BaseField f : subField.getSubFields()) {
                    if (!BaseField.canImport(f)) {
                        continue;
                    }
                    if (StringUtils.isEmpty(f.getResourceFieldId())) {
                        downOffSet.add(index);
                        setExtra(f, index);
                    } else {
                        hasReferenceColumns = true;
                    }
                    index++;
                }
                centerCells.add(subField.getName());
                continue;
            }
            setExtra(field, index++);
        }
        totalColumns = index;
    }

    private void setExtra(BaseField field, int index) {
        fieldIndexMap.put(field, index);
        if (field.needRequireCheck()) {
            requires.add(field.getName());
        }
        if (field.needRepeatCheck()) {
            uniques.add(field.getName());
        }
        if (field.multiple()) {
            multiples.add(field.getName());
        }
        if (field instanceof HasOption optionField && CollectionUtils.isNotEmpty(optionField.getOptions())) {
            // set options for data validation
            validationOptionMap.put(index, optionField.getOptions().stream().map(OptionProp::getLabel).toList());
        }
    }

    @Override
    public void afterSheetCreate(WriteWorkbookHolder writeWorkbookHolder, WriteSheetHolder writeSheetHolder) {
        Sheet sheet = writeSheetHolder.getSheet();
        if (Strings.CS.equals(sheet.getSheetName(), Translator.get(SheetKey.COMMENT))) {
            Row row1 = sheet.createRow(0);
            row1.setHeightInPoints(hasReferenceColumns ? 140 : 80);
            Cell cell1 = row1.createCell(0);
            String instruction = Translator.get("sheet.instruction");
            if (hasReferenceColumns) {
                instruction += Translator.get("sheet.instruction.reference");
                // 列数少时也为合并的须知单元格留出足够的换行宽度。
                sheet.setDefaultColumnWidth(Math.max(sheet.getDefaultColumnWidth(), 140 / totalColumns));
            }
            cell1.setCellValue(instruction);
            sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, totalColumns - 1));
            CellStyle style = writeWorkbookHolder.getWorkbook().createCellStyle();
            style.setWrapText(true);
            Font font = writeWorkbookHolder.getWorkbook().createFont();
            font.setFontHeightInPoints((short) 12);
            style.setFont(font);
            cell1.setCellStyle(style);
        }
        if (Strings.CS.equals(sheet.getSheetName(), Translator.get(SheetKey.DATA))) {
            // set data validation
            DataValidationHelper dataValidationHelper = sheet.getDataValidationHelper();
            validationOptionMap.forEach((k, v) -> {
                List<String> simpleOps = limitCellDropdown(v);
                DataValidationConstraint dvc = dataValidationHelper
                        .createExplicitListConstraint(simpleOps.toArray(String[]::new));
                DataValidation dataValidation = dataValidationHelper.createValidation(dvc,
                        new CellRangeAddressList(1, 1048575, k, k));
                sheet.addValidationData(dataValidation);
            });
        }
    }

    @Override
    public void afterRowDispose(RowWriteHandlerContext context) {
        Sheet sheet = context.getWriteSheetHolder().getSheet();
        int maxHeadRow = context.getWriteSheetHolder().getExcelWriteHeadProperty().getHeadRowNumber();
        if (BooleanUtils.isTrue(context.getHead()) && context.getRow().getRowNum() == maxHeadRow - 1
                && Strings.CS.equals(sheet.getSheetName(), Translator.get(SheetKey.DATA))) {
            mainSheet = sheet;
            drawingPatriarch = sheet.createDrawingPatriarch();
            fieldIndexMap.forEach((k, v) -> {
                if (k.needComment()) {
                    setComment(v, buildComment(k));
                }
                if (Strings.CS.equals(k.getType(), FieldType.INPUT.name())) {
                    if (k instanceof InputField inputField) {
                        if (Strings.CI.equals(inputField.getDefaultValueType(), "formula")
                                && StringUtils.isNotBlank(inputField.getFormula())) {
                            Map<String, Object> map = JSON.parseToMap(inputField.getFormula());
                            setComment(v, map.get("display").toString());
                        }
                    }
                }
            });
        }
    }

    @Override
    public void afterCellDispose(WriteSheetHolder writeSheetHolder, WriteTableHolder writeTableHolder,
            List<WriteCellData<?>> cellDataList, Cell cell, Head head, Integer relativeRowIndex, Boolean isHead) {
        // 设置样式
        WriteCellStyle headStyle = new WriteCellStyle();
        WriteFont font = new WriteFont();
        if (isHead) {
            if (requires.contains(cell.getStringCellValue())) {
                font.setColor(IndexedColors.RED.getIndex());
            }
            if (uniques.contains(cell.getStringCellValue())) {
                font.setBold(true);
            }
            if (multiples.contains(cell.getStringCellValue())) {
                font.setUnderline(Font.U_SINGLE);
            }
            if (centerCells.contains(cell.getStringCellValue())) {
                headStyle.setHorizontalAlignment(HorizontalAlignment.CENTER);
                headStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            }
        }
        font.setFontHeightInPoints((short) 12);
        headStyle.setWriteFont(font);
        if (CollectionUtils.isNotEmpty(cellDataList)) {
            WriteCellData<?> writeCellData = cellDataList.getFirst();
            writeCellData.setWriteCellStyle(headStyle);
        }
    }

    private void setComment(Integer index, String text) {
        if (index == null) {
            return;
        }
        Comment comment = drawingPatriarch.createCellComment(
                new XSSFClientAnchor(0, 0, 0, 0, index, downOffSet.contains(index) ? 1 : 0, index + 3, 1));
        comment.setString(new XSSFRichTextString(text));
        mainSheet.getRow(0).getCell(0).setCellComment(comment);
    }

    private String buildComment(BaseField field) {
        return switch (field.getType()) {
        case "INPUT_NUMBER" -> getNumberComment(field);
        case "DATE_TIME" -> getDateTimeComment(field);
        case "LOCATION" -> getLocationComment(field);
        case "INDUSTRY" -> getIndustryComment();
        default -> getOptionComment(field);
        };
    }

    private String getNumberComment(BaseField field) {
        StringBuilder sb = new StringBuilder();
        InputNumberField numberField = (InputNumberField) field;
        if (Strings.CS.equals(numberField.getNumberFormat(), NumberResolver.PERCENT_FORMAT)) {
            sb.append(Translator.get("format.preview")).append(": 99.9999%, ")
                    .append(Translator.get("keep.decimal.places"));
        } else {
            sb.append(Translator.get("format.preview")).append(": 9999999999.9, ")
                    .append(Translator.get("keep.decimal.places"));
        }
        return sb.toString();
    }

    private String getDateTimeComment(BaseField field) {
        StringBuilder sb = new StringBuilder();
        DateTimeField dateTimeField = (DateTimeField) field;
        if (Strings.CS.equals(dateTimeField.getDateType(), DateTimeResolver.DATETIME)) {
            sb.append(Translator.get("format.preview")).append(": 2025/8/6 20:23:59");
        } else if (Strings.CS.equals(dateTimeField.getDateType(), DateTimeResolver.DATE)) {
            sb.append(Translator.get("format.preview")).append(": 2025/8/6");
        } else {
            sb.append(Translator.get("format.preview")).append(": 2025/8");
        }
        return sb.toString();
    }

    private String getLocationComment(BaseField field) {
        StringBuilder sb = new StringBuilder();
        sb.append(Translator.get("format.preview")).append(": ");
        LocationField locationField = (LocationField) field;
        if (!Strings.CS.equals(locationField.getScope(), LocationResolver.CN)) {
            sb.append(Translator.get("location.c"));
            if (!Strings.CS.equals(locationField.getLocationType(), LocationResolver.C)) {
                sb.append("-");
            }
        }
        if (Strings.CS.equals(locationField.getLocationType(), LocationResolver.P)) {
            sb.append(Translator.get("location.p"));
        } else if (Strings.CS.equals(locationField.getLocationType(), LocationResolver.PC)) {
            sb.append(Translator.get("location.pc"));
        } else if (Strings.CS.equals(locationField.getLocationType(), LocationResolver.PCD)) {
            sb.append(Translator.get("location.pcd"));
        } else if (Strings.CS.equals(locationField.getLocationType(), LocationResolver.PCD_D)) {
            sb.append(Translator.get("location.pcd.detail"));
        }
        return sb.toString();
    }

    private String getIndustryComment() {
        return Translator.get("format.preview") + ": " + Translator.get("industry.tips");
    }

    private String getOptionComment(BaseField field) {
        if (field instanceof HasOption optionField) {
            List<OptionProp> options = optionField.getOptions();
            return Translator.get("option") + ": " + options.stream().map(OptionProp::getLabel).toList();
        }
        return null;
    }

    private static List<String> limitCellDropdown(List<String> options) {
        List<String> limitOps = new ArrayList<>();
        int currentLength = 0;
        for (String option : options) {
            if (option == null || option.isEmpty()) {
                continue;
            }
            int optionLength = option.length();
            int extra = CollectionUtils.isEmpty(limitOps) ? optionLength : optionLength + 1;
            if (currentLength + extra > MAX_DROPDOWN_LENGTH) {
                break;
            }
            limitOps.add(option);
            currentLength += extra;
        }
        return limitOps;
    }
}
