package cn.cordys.common.handler;

import cn.cordys.common.util.CompressUtils;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.StringTypeHandler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * 兼容历史明文的文本列压缩。实体字段由系统拦截器调用静态方法，独立 SQL 参数和投影显式指定此处理器。
 * 不能全局注册为 String 处理器，也不能对同一个字段叠加两种映射。
 */
public class CompressedTextHandler extends StringTypeHandler {

    private static final String PREFIX = "\u001eCRMZ1:";
    private static final int MIN_BYTES = 512;
    private static final int MAX_BYTES = (1 << 24) - 1;

    /**
     * 按 UTF-8 实际字节数比较，计入标记和 Base64 开销。超过 MEDIUMTEXT 容量的 LONGTEXT
     * 保留原文，避免写入超过读取上限的压缩值。原文恰好以标记开头时转义一次。
     */
    public static String encode(Object value) {
        String text = (String) value;
        if (text == null) {
            return null;
        }
        if (text.length() <= MAX_BYTES) {
            int bytes = text.getBytes(StandardCharsets.UTF_8).length;
            if (bytes >= MIN_BYTES && bytes <= MAX_BYTES) {
                String packed = (String) CompressUtils.zipString(text);
                if (!packed.equals(text) && PREFIX.length() + packed.length() < bytes) {
                    return PREFIX + packed;
                }
            }
        }
        return text.startsWith(PREFIX) ? PREFIX + text : text;
    }

    /**
     * 仅解压带版本标记的值，普通文本和旧版 JSON 原样返回。授权及快照校验必须使用还原后的原文。
     */
    public static String decode(Object value) throws SQLException {
        String text = (String) value;
        if (text == null || !text.startsWith(PREFIX)) {
            return text;
        }
        if (text.startsWith(PREFIX, PREFIX.length())) {
            return text.substring(PREFIX.length());
        }
        if (text.length() >= MAX_BYTES) {
            throw new SQLException("压缩文本超出限制");
        }
        try {
            return CompressUtils.unzipString(text.substring(PREFIX.length()), MAX_BYTES);
        } catch (IOException | IllegalArgumentException e) {
            throw new SQLException("压缩文本解码失败", e);
        }
    }

    @Override
    public void setNonNullParameter(PreparedStatement ps, int index, String parameter, JdbcType jdbcType)
            throws SQLException {
        ps.setString(index, encode(parameter));
    }

    @Override
    public String getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return decode(rs.getString(columnName));
    }

    @Override
    public String getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return decode(rs.getString(columnIndex));
    }

    @Override
    public String getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return decode(cs.getString(columnIndex));
    }
}
