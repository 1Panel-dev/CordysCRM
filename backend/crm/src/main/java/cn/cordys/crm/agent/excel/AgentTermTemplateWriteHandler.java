package cn.cordys.crm.agent.excel;

import cn.idev.excel.metadata.data.WriteCellData;
import cn.idev.excel.write.handler.CellWriteHandler;
import cn.idev.excel.write.handler.context.CellWriteHandlerContext;
import cn.idev.excel.write.metadata.style.WriteCellStyle;
import cn.idev.excel.write.metadata.style.WriteFont;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.ClientAnchor;
import org.apache.poi.ss.usermodel.Comment;
import org.apache.poi.ss.usermodel.CreationHelper;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Sheet;

import java.util.HashSet;
import java.util.Set;

/**
 * 术语导入模板写处理器：标准术语表头标红，各列附长度说明批注并加宽列。
 */
public class AgentTermTemplateWriteHandler implements CellWriteHandler {

    /**
     * 模板列数(标准术语、同义词、禁用词、使用场景、系统映射)。
     */
    private static final int COLUMN_COUNT = 5;
    /**
     * 列宽：为原列宽(25)的两倍。
     */
    private static final int COLUMN_WIDTH = 15 * 256;
    /**
     * 长度说明批注。
     */
    private static final String LENGTH_COMMENT = "长度不超过255个字符";
    /**
     * 已添加批注的列，避免流式写入时同一表头被多次回调重复创建批注。
     */
    private final Set<Integer> commentedColumns = new HashSet<>();

    @Override
    public void afterCellDispose(CellWriteHandlerContext context) {
        if (!Boolean.TRUE.equals(context.getHead())) {
            return;
        }
        int columnIndex = context.getColumnIndex();
        if (columnIndex >= COLUMN_COUNT) {
            return;
        }
        Sheet sheet = context.getWriteSheetHolder().getSheet();
        sheet.setColumnWidth(columnIndex, COLUMN_WIDTH);

        WriteCellData<?> cellData = context.getFirstCellData();
        if (cellData == null) {
            return;
        }
        if (columnIndex == 0) {
            WriteCellStyle style = cellData.getOrCreateStyle();
            WriteFont font = style.getWriteFont();
            if (font == null) {
                font = new WriteFont();
                style.setWriteFont(font);
            }
            font.setColor(IndexedColors.RED.getIndex());
            font.setBold(true);
        }

        if (!commentedColumns.add(columnIndex)) {
            return;
        }
        Cell cell = context.getCell();
        // 工作簿由导出器持有并关闭，当前回调只添加批注。
        CreationHelper helper = context.getWriteWorkbookHolder().getWorkbook().getCreationHelper();
        ClientAnchor anchor = helper.createClientAnchor();
        anchor.setCol1(columnIndex);
        anchor.setRow1(0);
        anchor.setCol2(columnIndex + 1);
        anchor.setRow2(1);
        Comment comment = sheet.createDrawingPatriarch().createCellComment(anchor);
        comment.setString(helper.createRichTextString(LENGTH_COMMENT));
        cell.setCellComment(comment);
    }
}
