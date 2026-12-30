package cn.cordys.crm.agent.excel;

import cn.idev.excel.annotation.ExcelProperty;
import cn.idev.excel.annotation.write.style.ColumnWidth;
import lombok.Data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 智能体术语导入 Excel 行数据
 */
@Data
@ColumnWidth(25)
public class AgentTermExcelRow {

    /**
     * 表头顺序必须与字段声明顺序保持一致，
     * 同时和 {@link #standardTerm} 等字段上的 {@link ExcelProperty} 名称一致。
     */
    private static final List<String> HEAD_NAMES = List.of(
            "标准术语", "同义词", "禁用词", "使用场景", "系统映射"
    );
    @ExcelProperty("标准术语")
    private String standardTerm;
    @ExcelProperty("同义词")
    private String alsoCalled;
    @ExcelProperty("禁用词")
    private String avoidThese;
    @ExcelProperty("使用场景")
    private String useCase;
    @ExcelProperty("系统映射")
    private String systemReference;

    public static List<List<String>> getHeads() {
        List<List<String>> heads = new ArrayList<>(HEAD_NAMES.size());
        for (String name : HEAD_NAMES) {
            heads.add(Collections.singletonList(name));
        }
        return heads;
    }
}
