package iuh.fit.identityservice.repository;

import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.enums.SystemRole;
import iuh.fit.identityservice.model.enums.UserStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@ActiveProfiles("test")
class UserRepositoryTest {

    @Autowired
    private UserRepository userRepository;

    @Test
    void persistsUserWithGeneratedIdAndEnumDefaults() {
        User saved = userRepository.save(User.builder()
                .email("phase0@nexushub.test")
                .password("hashed")
                .firstName("Phase")
                .lastName("Zero")
                .build());

        assertThat(saved.getId()).isNotBlank();
        assertThat(saved.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(saved.getSystemRole()).isEqualTo(SystemRole.USER);
    }

    @Test
    void findsUserByEmail() {
        userRepository.save(User.builder()
                .email("lookup@nexushub.test")
                .password("hashed")
                .build());

        Optional<User> found = userRepository.findUserByEmail("lookup@nexushub.test");

        assertThat(found).isPresent();
        assertThat(found.get().getEmail()).isEqualTo("lookup@nexushub.test");
    }
}
