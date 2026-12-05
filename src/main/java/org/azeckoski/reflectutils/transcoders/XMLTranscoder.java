package org.azeckoski.reflectutils.transcoders;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonProcessingException;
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
import java.lang.reflect.Array;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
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
        scalarTypes.addSerializer(BigDecimal.class, new TypedScalarSerializer<>(BigDecimal.class, "decimal"));
        for (Class<?> arrayType : List.of(boolean[].class, short[].class, int[].class, long[].class, float[].class, double[].class)) {
            scalarTypes.addSerializer(new PrimitiveArraySerializer(arrayType));
        }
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
    @SuppressWarnings("unchecked")
    public Map<String, Object> decode(String string) {
        Objects.requireNonNull(string, "string cannot be null");
        try {
            JsonNode node = mapper.readTree(string);
            if (node == null || node.isNull()) {
                return new LinkedHashMap<>();
            }
            Object decoded = coerceValue(mapper.convertValue(node, Object.class));
            if (decoded instanceof Map<?, ?> map) {
                return (Map<String, Object>) map;
            }
            Map<String, Object> result = new LinkedHashMap<>();
            result.put(DATA_KEY, decoded);
            return result;
        } catch (IOException e) {
            throw new IllegalArgumentException("Failed to decode XML", e);
        }
    }

    private Object coerceValue(Object value) {
        if (value instanceof Map<?, ?> map) {
            if (map.size() == 2 && map.get("") instanceof String text) {
                if ("number".equals(map.get("type"))) {
                    return parseNumber(text);
                }
                if ("decimal".equals(map.get("type"))) {
                    try {
                        return new BigDecimal(text);
                    } catch (NumberFormatException ignored) {
                        return text;
                    }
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
            List<Object> list = new ArrayList<>();
            for (Object item : iterable) {
                list.add(coerceValue(item));
            }
            return list;
        }
        return value;
    }

    private Object parseNumber(String text) {
        try {
            Number number = NUMBERS.readValue(text, Number.class);
            if (number instanceof Double && text.replace("+", "").replace("-", "").length() >= 17) {
                return new BigDecimal(text);
            }
            return number;
        } catch (IOException | NumberFormatException e) {
            return text;
        }
    }

    private static class PrimitiveArraySerializer extends StdSerializer<Object> {

        PrimitiveArraySerializer(Class<?> arrayType) {
            super(arrayType, false);
        }

        @Override
        public void serialize(Object array, JsonGenerator generator, SerializerProvider provider) throws IOException {
            generator.writeStartArray(array);
            int length = Array.getLength(array);
            for (int index = 0; index < length; index++) {
                provider.defaultSerializeValue(Array.get(array, index), generator);
            }
            generator.writeEndArray();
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
