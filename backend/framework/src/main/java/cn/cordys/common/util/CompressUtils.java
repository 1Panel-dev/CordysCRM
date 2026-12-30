package cn.cordys.common.util;

import org.apache.commons.codec.binary.Base64;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;
import java.util.zip.InflaterOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

public class CompressUtils {

    private CompressUtils() {
    }

    /**
     * Zip压缩
     *
     * @param data 待压缩数据
     * @return 压缩后数据
     */
    public static Object zip(Object data) {
        if (!(data instanceof byte[] temp)) {
            return data;
        }

        try (ByteArrayOutputStream bos = new ByteArrayOutputStream();
                ZipOutputStream zip = new ZipOutputStream(bos)) {
            ZipEntry entry = new ZipEntry("zip");
            zip.putNextEntry(entry);
            zip.write(temp);
            zip.closeEntry();
            return bos.toByteArray();
        } catch (Exception e) {
            return data;
        }
    }

    /**
     * Zip解压
     *
     * @param data 待解压数据
     * @return 解压后数据
     */
    public static Object unzip(Object data) {
        if (!(data instanceof byte[] temp)) {
            return data;
        }

        try (ByteArrayInputStream bis = new ByteArrayInputStream(temp);
                ZipInputStream zip = new ZipInputStream(bis)) {
            ByteArrayOutputStream bas = new ByteArrayOutputStream();

            // 处理压缩包中的每个条目
            while (zip.getNextEntry() != null) {
                byte[] buf = new byte[1024];
                int num;

                // 读取数据到缓冲区并写入输出流
                while ((num = zip.read(buf)) != -1) {
                    bas.write(buf, 0, num);
                }
            }

            return bas.toByteArray();
        } catch (Exception e) {
            return data;
        }
    }

    public static Object zipString(Object data) {
        if (!(data instanceof String text)) {
            return data;
        }
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            try (DeflaterOutputStream deflaterOutputStream = new DeflaterOutputStream(out)) {
                deflaterOutputStream.write(text.getBytes(StandardCharsets.UTF_8));
            }
            return Base64.encodeBase64String(out.toByteArray());
        } catch (Exception e) {
            return data;
        }
    }

    public static Object unzipString(Object data) {
        if (!(data instanceof String text)) {
            return data;
        }
        try (ByteArrayOutputStream os = new ByteArrayOutputStream()) {
            try (OutputStream outputStream = new InflaterOutputStream(os)) {
                outputStream.write(Base64.decodeBase64(text));
            }
            return os.toString(StandardCharsets.UTF_8);
        } catch (Exception e) {
            return data;
        }
    }

    /**
     * 还原已明确标记为 {@link #zipString(Object)} 格式的文本。限制实际输出字节数，
     * 格式错误或数据截断时抛出异常，避免把损坏的压缩值当作业务原文。
     */
    public static String unzipString(String text, int maxBytes) throws IOException {
        byte[] packed = java.util.Base64.getDecoder().decode(text);
        Inflater inflater = new Inflater();
        try (var input = new InflaterInputStream(new ByteArrayInputStream(packed), inflater)) {
            byte[] plain = input.readNBytes(maxBytes);
            if (input.read() != -1) {
                throw new IOException("解压后的文本超出限制");
            }
            // 需要外部字典、缺少校验尾或附加了第二段数据时，不能接受已解出的部分内容。
            if (!inflater.finished() || inflater.getBytesRead() != packed.length) {
                throw new IOException("压缩文本格式无效");
            }
            return new String(plain, StandardCharsets.UTF_8);
        } finally {
            inflater.end();
        }
    }
}
