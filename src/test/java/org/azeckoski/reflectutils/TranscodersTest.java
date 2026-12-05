package org.azeckoski.reflectutils;

import org.azeckoski.reflectutils.transcoders.JSONTranscoder;
import org.azeckoski.reflectutils.transcoders.Transcoder;
import org.azeckoski.reflectutils.transcoders.XMLTranscoder;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TranscodersTest {

    @Test
    void jsonEncodeDecodeRoundTrip() {
        Transcoder transcoder = new JSONTranscoder();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", "reflectutils");
        payload.put("version", 21);

        String encoded = transcoder.encode(payload, null, null);
        Map<String, Object> decoded = transcoder.decode(encoded);

        assertEquals("reflectutils", decoded.get("name"));
        assertEquals(21, decoded.get("version"));
    }

    @Test
    void jsonEncodeWithProperties() {
        Transcoder transcoder = new JSONTranscoder(true, true, true);
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("meta", "test");

        String encoded = transcoder.encode(new TestBean("alpha"), "bean", properties);
        Map<String, Object> decoded = transcoder.decode(encoded);

        assertEquals("test", decoded.get("meta"));
        Map<String, Object> bean = (Map<String, Object>) decoded.get("bean");
        assertEquals("alpha", bean.get("value"));
    }

    @Test
    void xmlEncodeDecodeRoundTrip() {
        Transcoder transcoder = new XMLTranscoder();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("project", "reflectutils");
        payload.put("jdk", 21);
        payload.put("large", 3_000_000_000L);
        payload.put("decimal", 1.5);
        payload.put("precise", new BigDecimal("9007199254740993.5"));
        payload.put("flag", true);
        payload.put("zip", "02138");
        payload.put("version", "1.50");
        payload.put("literal", "true");

        String encoded = transcoder.encode(payload, null, null);
        Map<String, Object> decoded = transcoder.decode(encoded);

        assertEquals("reflectutils", decoded.get("project"));
        assertEquals(payload, decoded);
    }

    @Test
    void xmlPreservesPrimitiveArrayElements() {
        Transcoder transcoder = new XMLTranscoder();
        Map<String, Object> values = Map.of("numbers", new int[] {1, 2}, "flags", new boolean[] {true, false});
        Map<String, Object> decoded = transcoder.decode(transcoder.encode(values, null, null));
        assertEquals(List.of(1, 2), decoded.get("numbers"));
        assertEquals(List.of(true, false), decoded.get("flags"));
    }

    @Test
    void xmlDecodesTypedScalarAtRoot() {
        Transcoder transcoder = new XMLTranscoder();
        assertEquals(Map.of(Transcoder.DATA_KEY, true), transcoder.decode(transcoder.encode(true, null, null)));
        assertEquals(Map.of(Transcoder.DATA_KEY, 5), transcoder.decode(transcoder.encode(5, null, null)));
        assertEquals(new BigDecimal("9007199254740993.5"),
                transcoder.decode("<root><value type=\"number\">9007199254740993.5</value></root>").get("value"));
    }

    private static class TestBean {
        private final String value;

        TestBean(String value) {
            this.value = value;
        }

        public String getValue() {
            return value;
        }
    }
}
