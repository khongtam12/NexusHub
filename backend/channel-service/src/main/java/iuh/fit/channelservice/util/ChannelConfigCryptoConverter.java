package iuh.fit.channelservice.util;

import iuh.fit.channelservice.policy.ChannelConfigPolicies;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

@Component
@Converter
@RequiredArgsConstructor
public class ChannelConfigCryptoConverter implements AttributeConverter<Map<String, Object>, Map<String, Object>> {

    private final SecretCipher secretCipher;
    private final ChannelConfigPolicies configPolicies;

    @Override
    public Map<String, Object> convertToDatabaseColumn(Map<String, Object> config) {
        return transform(config, true);
    }

    @Override
    public Map<String, Object> convertToEntityAttribute(Map<String, Object> stored) {
        return transform(stored, false);
    }

    private Map<String, Object> transform(Map<String, Object> source, boolean encrypting) {
        if (source == null) {
            return null;
        }
        Map<String, Object> result = new LinkedHashMap<>(source.size());
        for (Map.Entry<String, Object> entry : source.entrySet()) {
            Object value = entry.getValue();
            if (configPolicies.secretKeys().contains(entry.getKey()) && value instanceof String text) {
                result.put(entry.getKey(), encrypting ? secretCipher.encrypt(text) : secretCipher.decrypt(text));
            } else {
                result.put(entry.getKey(), value);
            }
        }
        return result;
    }
}
