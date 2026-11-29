package com.shopverse.userservice.repository;

import com.shopverse.userservice.entity.BaseEntity;
import com.shopverse.userservice.entity.Role;
import com.shopverse.userservice.entity.User;
import com.shopverse.userservice.entity.UserStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class UserRepositoryTest {

    @Autowired
    private UserRepository userRepository;

    @Test
    @DisplayName("Persist user and find by ID with generated identity, DATETIME audit timestamps and modified_by")
    void saveAndFindById() {
        User user = User.createNew("John Doe", "john.doe@example.com", "+1234567890", "self-registration");
        User saved = userRepository.saveAndFlush(user);

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getUpdatedAt()).isNotNull();
        assertThat(saved.getCreatedAt()).isInstanceOf(LocalDateTime.class);
        assertThat(saved.getUpdatedAt()).isInstanceOf(LocalDateTime.class);
        assertThat(saved.getModifiedBy()).isEqualTo("self-registration");

        assertThat(saved.getPasswordHash()).isNotNull();

        Optional<User> found = userRepository.findById(saved.getId());
        assertThat(found).isPresent();
        assertThat(found.get().getName()).isEqualTo("John Doe");
        assertThat(found.get().getEmail()).isEqualTo("john.doe@example.com");
        assertThat(found.get().getPhone()).isEqualTo("+1234567890");
        assertThat(found.get().getPasswordHash()).isNotNull();
        assertThat(found.get().getRole()).isEqualTo(Role.USER);
        assertThat(found.get().getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(found.get().getModifiedBy()).isEqualTo("self-registration");
        assertThat(found.get().getCreatedAt()).isEqualTo(saved.getCreatedAt());
    }

    @Test
    @DisplayName("Verify User entity declares only the 7 specific fields, with id and timestamps inherited from BaseEntity")
    void verifyEntityFieldStructure() {
        assertThat(BaseEntity.class.isAssignableFrom(User.class)).isTrue();

        List<String> userFieldNames = Arrays.stream(User.class.getDeclaredFields())
                .map(java.lang.reflect.Field::getName)
                .toList();

        assertThat(userFieldNames)
                .doesNotContain("id", "createdAt", "updatedAt", "password")
                .containsExactlyInAnyOrder("name", "email", "phone", "passwordHash", "role", "status", "modifiedBy");
    }

    @Test
    @DisplayName("Find user by email")
    void findByEmail() {
        User user = User.createNew("alice@example.com", "alice@example.com", "+14155551234", "system");
        userRepository.saveAndFlush(user);

        Optional<User> found = userRepository.findByEmail("alice@example.com");
        assertThat(found).isPresent();
        assertThat(found.get().getName()).isEqualTo("alice@example.com");

        Optional<User> notFound = userRepository.findByEmail("nonexistent@example.com");
        assertThat(notFound).isEmpty();
    }

    @Test
    @DisplayName("existsByEmail returns true for existing email and false for unknown")
    void existsByEmail() {
        User user = User.createNew("Bob Jones", "bob@example.com", null, "admin");
        userRepository.saveAndFlush(user);

        assertThat(userRepository.existsByEmail("bob@example.com")).isTrue();
        assertThat(userRepository.existsByEmail("nobody@example.com")).isFalse();
    }

    @Test
    @DisplayName("existsByPhone returns true for existing phone and false for unknown")
    void existsByPhone() {
        User user = User.createNew("Charlie", "charlie@example.com", "+15551234567", "system");
        userRepository.saveAndFlush(user);

        assertThat(userRepository.existsByPhone("+15551234567")).isTrue();
        assertThat(userRepository.existsByPhone("+15559999999")).isFalse();
    }


    @Test
    @DisplayName("Database enforces unique constraint on email")
    void duplicateEmail_ThrowsDataIntegrityViolationException() {
        User first = User.createNew("First User", "unique@example.com", null, "system");
        userRepository.saveAndFlush(first);

        User duplicate = User.createNew("Second User", "unique@example.com", null, "system");

        assertThatThrownBy(() -> userRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("Database enforces unique constraint on phone")
    void duplicatePhone_ThrowsDataIntegrityViolationException() {
        User first = User.createNew("First User", "first@example.com", "+15551112233", "system");
        userRepository.saveAndFlush(first);

        User duplicate = User.createNew("Second User", "second@example.com", "+15551112233", "system");

        assertThatThrownBy(() -> userRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}

