package iuh.fit.contactservice.service;

import java.time.LocalDateTime;
import java.util.Map;

public final class SegmentFieldRegistry {

    public record FieldMeta(String column, Class<?> javaType) {}

    public static final Map<String, FieldMeta> CONTACT_FIELDS = Map.of(
            "status", new FieldMeta("status", String.class),
            "type", new FieldMeta("type", String.class),
            "name", new FieldMeta("name", String.class),
            "email", new FieldMeta("email", String.class),
            "phone", new FieldMeta("phone", String.class),
            "createdAt", new FieldMeta("created_at", LocalDateTime.class),
            "lastActivityAt", new FieldMeta("last_activity_at", LocalDateTime.class),
            "emailSubscribed", new FieldMeta("email_subscribed", Boolean.class)
    );

    public static final Map<String, FieldMeta> COMPANY_FIELDS = Map.of(
            "name", new FieldMeta("name", String.class),
            "website", new FieldMeta("website", String.class),
            "industry", new FieldMeta("industry", String.class),
            "size", new FieldMeta("size", Integer.class),
            "createdAt", new FieldMeta("created_at", LocalDateTime.class)
    );

    private SegmentFieldRegistry() {
    }
}
