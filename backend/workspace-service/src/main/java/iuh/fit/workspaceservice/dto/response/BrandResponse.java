package iuh.fit.workspaceservice.dto.response;

import iuh.fit.workspaceservice.model.Brand;

import java.time.LocalDateTime;

public record BrandResponse(
        String id,
        String name,
        String logoUrl,
        boolean isDefault,
        boolean archived,
        LocalDateTime createdAt) {

    public static BrandResponse from(Brand brand) {
        return new BrandResponse(
                brand.getId(),
                brand.getName(),
                brand.getLogoUrl(),
                brand.isDefaultBrand(),
                brand.getArchivedAt() != null,
                brand.getCreatedAt());
    }
}
