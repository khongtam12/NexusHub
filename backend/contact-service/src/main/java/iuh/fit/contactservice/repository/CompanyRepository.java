package iuh.fit.contactservice.repository;

import iuh.fit.contactservice.model.Company;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface CompanyRepository extends JpaRepository<Company, String>, JpaSpecificationExecutor<Company> {
    Company findByTenantIdAndId(String tenantId, String id);

    Optional<Company> findByTenantIdAndName(String tenantId, String name);

    Optional<Company> findByTenantIdAndNameIgnoreCase(String tenantId, String name);

    @Modifying
    @Query(value = "UPDATE companies SET custom_attributes = custom_attributes - :key "
            + "WHERE tenant_id = :tenantId AND jsonb_exists(custom_attributes, :key)", nativeQuery = true)
    int removeCustomAttributeKey(@Param("tenantId") String tenantId, @Param("key") String key);
}
