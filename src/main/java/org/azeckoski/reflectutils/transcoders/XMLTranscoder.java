package org.azeckoski.reflectutils.transcoders;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlText;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Jackson-backed implementation for XML encoding/decoding.
 */
public class XMLTranscoder implements Transcoder {

    private static final ObjectMapper NUMBERS = new ObjectMapper();

    private final XmlMapper mapper;

    public XMLTranscoder() {
        this(false, true);
    }

    public XMLTranscoder(boolean humanOutput, boolean includeNulls) {
        SimpleModule scalarTypes = new SimpleModule();
        scalarTypes.addSerializer(Number.class, new TypedScalarSerializer<>(Number.class, "number"));
        TypedScalarSerializer<Boolean> booleanSerializer = new TypedScalarSerializer<>(Boolean.class, "boolean");
        scalarTypes.addSerializer(Boolean.class, booleanSerializer);
        scalarTypes.addSerializer(boolean.class, booleanSerializer);
        this.mapper = XmlMapper.builder().addModule(scalarTypes).build();
        if (humanOutput) {
            this.mapper.enable(SerializationFeature.INDENT_OUTPUT);
        }
        if (!includeNulls) {
            this.mapper.setSerializationInclusion(JsonInclude.Include.NON_NULL);
        }
    }

    @Override
    public String getHandledFormat() {
        return "xml";
    }

    @Override
    public String encode(Object object, String name, Map<String, Object> properties) {
        Objects.requireNonNull(object, "object cannot be null");
        try {
            Object payload = buildPayload(object, name, properties);
            return mapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Failed to encode object to XML", e);
        }
    }

    private Object buildPayload(Object object, String name, Map<String, Object> properties) {
        boolean hasName = name != null && !name.isEmpty();
        boolean hasProperties = properties != null && !properties.isEmpty();

        if (!hasName && !hasProperties) {
            return object;
        }

        Map<String, Object> envelope = new LinkedHashMap<>();
        if (hasProperties) {
            envelope.putAll(properties);
        }
        String key = hasName ? name : DATA_KEY;
        envelope.put(key, object);
        return envelope;
    }

    @Override
    public Map<String, Object> decode(String string) {
        Objects.requireNonNull(string, "string cannot be null");
        try {
            JsonNode node = mapper.readTree(string);
            if (node == null || node.isNull()) {
                return new LinkedHashMap<>();
            }
            if (node.isObject()) {
                Map<String, Object> result = mapper.convertValue(node, new TypeReference<Map<String, Object>>() {});
                return sanitize(result);
            }
            Map<String, Object> result = new LinkedHashMap<>();
            result.put(DATA_KEY, mapper.convertValue(node, Object.class));
            return sanitize(result);
        } catch (IOException e) {
            throw new IllegalArgumentException("Failed to decode XML", e);
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> sanitize(Map<String, Object> source) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : source.entrySet()) {
            result.put(entry.getKey(), coerceValue(entry.getValue()));
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private Object coerceValue(Object value) {
        if (value instanceof Map<?, ?> map) {
            if (map.size() == 2 && map.get("") instanceof String text) {
                if ("number".equals(map.get("type"))) {
                    return parseNumber(text);
                }
                if ("boolean".equals(map.get("type"))) {
                    return Boolean.valueOf(text);
                }
            }
            Map<String, Object> coerced = new LinkedHashMap<>();
            map.forEach((k, v) -> coerced.put(String.valueOf(k), coerceValue(v)));
            return coerced;
        }
        if (value instanceof Iterable<?> iterable) {
            java.util.List<Object> list = new java.util.ArrayList<>();
            for (Object item : iterable) {
                list.add(coerceValue(item));
            }
            return list;
        }
        return value;
    }

    private Object parseNumber(String text) {
        try {
            return NUMBERS.readValue(text, Number.class);
        } catch (IOException e) {
            return text;
        }
    }

    private record TypedScalar(@JacksonXmlProperty(isAttribute = true) String type, @JacksonXmlText String value) {
    }

    private static class TypedScalarSerializer<T> extends StdSerializer<T> {
        private final String type;

        TypedScalarSerializer(Class<T> valueClass, String type) {
            super(valueClass);
            this.type = type;
        }

        @Override
        public void serialize(T value, JsonGenerator generator, SerializerProvider provider) throws IOException {
            provider.defaultSerializeValue(new TypedScalar(type, value.toString()), generator);
        }
    }
}
