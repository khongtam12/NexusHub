package iuh.fit.workspaceservice.repository;

import iuh.fit.workspaceservice.model.Brand;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface BrandRepository extends JpaRepository<Brand, String> {
    List<Brand> findByTenant_IdOrderByDefaultBrandDescNameAsc(String tenantId);

    List<Brand> findByTenant_IdAndArchivedAtIsNullOrderByDefaultBrandDescNameAsc(String tenantId);

    Optional<Brand> findByIdAndTenant_Id(String id, String tenantId);

    boolean existsByTenant_IdAndNameIgnoreCase(String tenantId, String name);

    boolean existsByTenant_IdAndNameIgnoreCaseAndIdNot(String tenantId, String name, String id);

    long countByTenant_IdAndArchivedAtIsNull(String tenantId);

    @Modifying
    @Query("UPDATE Brand b SET b.defaultBrand = false WHERE b.tenant.id = :tenantId AND b.id <> :brandId AND b.defaultBrand = true")
    int clearDefaultExcept(@Param("tenantId") String tenantId, @Param("brandId") String brandId);
}
