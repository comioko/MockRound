package cn.mockround.common;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class Json {
    private final ObjectMapper mapper;

    public Json(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    public String write(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialize data", e);
        }
    }

    public <T> T read(String raw, Class<T> type) {
        try {
            return mapper.readValue(raw, type);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Invalid data format", e);
        }
    }

    public <T> List<T> list(String raw, Class<T> element) {
        if (raw == null) return List.of();
        try {
            return mapper.readValue(raw, mapper.getTypeFactory().constructCollectionType(List.class, element));
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Invalid list format", e);
        }
    }
}
