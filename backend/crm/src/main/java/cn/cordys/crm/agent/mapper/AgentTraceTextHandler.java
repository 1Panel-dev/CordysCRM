package cn.cordys.crm.agent.mapper;

import cn.cordys.common.util.CompressUtils;
import org.apache.ibatis.type.StringTypeHandler;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.CallableStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 只在执行日志详情显式解码。兼容历史 UTF-8 明文和 CRM 单条目 ZIP，列表查询不触碰大字段。
 */
public class AgentTraceTextHandler extends StringTypeHandler {

    private static final int MIN_COMPRESS_BYTES = 512;
    private static final int MAX_CONTENT_BYTES = 1 << 20;

    /**
     * 短文本和压缩后未缩小的内容保留原样，避免 ZIP 头增大存储。
     */
    public static byte[] encode(byte[] data) {
        if (data == null || data.length < MIN_COMPRESS_BYTES) {
            return data;
        }
        byte[] packed = (byte[]) CompressUtils.zip(data);
        return packed.length < data.length ? packed : data;
    }

    public static String decode(byte[] data) throws SQLException {
        if (data == null) {
            return null;
        }
        if (data.length >= 4 && data[0] == 'P' && data[1] == 'K' && data[2] == 3 && data[3] == 4) {
            return decodeArchive(data);
        }
        return new String(data, StandardCharsets.UTF_8);
    }

    /**
     * 日志只接受 CRM 写出的单个条目，限制实际解压量，损坏的压缩数据不能作为明文返回。
     */
    private static String decodeArchive(byte[] data) throws SQLException {
        try (var input = new ZipInputStream(new ByteArrayInputStream(data))) {
            ZipEntry entry = input.getNextEntry();
            if (entry == null || !"zip".equals(entry.getName())) {
                throw new SQLException("执行日志压缩格式无效");
            }
            byte[] plain = input.readNBytes(MAX_CONTENT_BYTES + 1);
            if (plain.length > MAX_CONTENT_BYTES || input.getNextEntry() != null) {
                throw new SQLException("执行日志压缩内容超限");
            }
            return new String(plain, StandardCharsets.UTF_8);
        } catch (IOException | IllegalArgumentException e) {
            throw new SQLException("执行日志解压失败", e);
        }
    }

    @Override
    public String getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return decode(rs.getBytes(columnName));
    }

    @Override
    public String getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return decode(rs.getBytes(columnIndex));
    }

    @Override
    public String getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return decode(cs.getBytes(columnIndex));
    }
}
