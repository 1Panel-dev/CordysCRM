package cn.cordys.crm.system.service;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

class WebpImageIoTest {

    @Test
    void appRuntimeProvidesWebpReader() throws IOException {
        // 1×1 无损 WebP 样本，用于验证应用运行时的 ImageIO 插件装配。
        byte[] bytes = Base64.getDecoder().decode("UklGRhoAAABXRUJQVlA4TA0AAAAvAAAAEAcQERGIiP4HAA==");
        try (var imageStream = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(imageStream);
            assertThat(readers.hasNext()).isTrue();
            var reader = readers.next();
            try {
                reader.setInput(imageStream);
                assertThat(reader.getFormatName()).isEqualToIgnoringCase("webp");
                assertThat(reader.getWidth(0)).isEqualTo(1);
                assertThat(reader.getHeight(0)).isEqualTo(1);
            } finally {
                reader.dispose();
            }
        }
    }
}
