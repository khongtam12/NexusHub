package iuh.fit.identityservice.repository;

import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.enums.SystemRole;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User,String>, JpaSpecificationExecutor<User> {

    Optional<User> findUserByEmail(String email);

    Optional<User> findByGoogleId(String googleId);

    long countBySystemRole(SystemRole systemRole);
}
