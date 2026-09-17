package iuh.fit.channelservice.util;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@Converter
@RequiredArgsConstructor
public class EncryptedStringConverter implements AttributeConverter<String, String> {

    private final SecretCipher secretCipher;

    @Override
    public String convertToDatabaseColumn(String plaintext) {
        return secretCipher.encrypt(plaintext);
    }

    @Override
    public String convertToEntityAttribute(String stored) {
        return secretCipher.decrypt(stored);
    }
}
