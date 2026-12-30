package cn.cordys.common.handler;

import cn.cordys.common.util.CompressUtils;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Base64;
import java.util.Random;

import static cn.cordys.common.handler.CompressedTextHandler.decode;
import static cn.cordys.common.handler.CompressedTextHandler.encode;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompressedTextHandlerTest {

    @Test
    void compressesOnlyWhenItSavesBytesIncludingBase64AndMarker() throws SQLException {
        assertNull(encode(null));
        assertNull(decode(null));
        assertEquals("", encode(""));
        String small = "客".repeat(170) + "a";
        assertEquals(511, small.getBytes(UTF_8).length);
        assertEquals(small, encode(small));
        String boundary = small + "b";
        String packed = encode(boundary);
        assertTrue(packed.getBytes(UTF_8).length < 512);
        assertTrue(packed.endsWith((String) CompressUtils.zipString(boundary)));
        assertEquals(boundary, decode(packed));

        byte[] random = new byte[4096];
        new Random(17).nextBytes(random);
        String incompressible = Base64.getEncoder().encodeToString(random);
        assertEquals(incompressible, encode(incompressible));
    }

    @Test
    void preservesLegacyPlainTextAndUserTextThatLooksCompressed() throws SQLException {
        String text = "历史记录\r\n客户😀".repeat(100);
        assertEquals(text, decode(text));
        String legacyBase64 = (String) CompressUtils.zipString(text);
        assertEquals(legacyBase64, decode(legacyBase64));
        String copied = encode(text);
        assertEquals(copied, decode(encode(copied)));
    }

    @Test
    void restoresMessagesLargerThanTheTraceLimitAndLeavesOversizedLongTextPlain() throws SQLException {
        String large = "客户😀".repeat(110_000);
        String stored = encode(large);
        assertTrue(stored.length() < large.length());
        assertEquals(large, decode(stored));
        String oversized = "x".repeat(1 << 24);
        assertEquals(oversized, encode(oversized));
    }

    @Test
    void rejectsCorruptionAndLimitsInflatedUtf8Bytes() throws Exception {
        String text = "流程".repeat(100);
        String stored = encode(text);
        assertThrows(SQLException.class, () -> decode(stored.substring(0, stored.length() - 4)));
        assertThrows(SQLException.class, () -> decode(stored + "!"));
        String packed = (String) CompressUtils.zipString(text);
        int bytes = text.getBytes(UTF_8).length;
        assertEquals(text, CompressUtils.unzipString(packed, bytes));
        assertThrows(IOException.class, () -> CompressUtils.unzipString(packed, bytes - 1));

        byte[] data = Base64.getDecoder().decode(packed);
        String extra = Base64.getEncoder().encodeToString(Arrays.copyOf(data, data.length + 1));
        assertThrows(IOException.class, () -> CompressUtils.unzipString(extra, bytes));
    }
}
