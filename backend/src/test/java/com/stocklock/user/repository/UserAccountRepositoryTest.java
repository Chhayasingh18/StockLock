package com.stocklock.user.repository;

import com.stocklock.user.entity.UserAccount;
import com.stocklock.user.entity.UserRole;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class UserAccountRepositoryTest {

    @Autowired
    private UserAccountRepository userAccountRepository;

    @Test
    @DisplayName("Should persist user account, generate UUID, and retrieve by email ignoring case")
    void shouldPersistAndRetrieveUserAccount() {
        UserAccount user = new UserAccount(
                "engineer@stocklock.io",
                "hashed_password_123",
                "Senior Engineer",
                UserRole.SELLER
        );

        UserAccount saved = userAccountRepository.save(user);

        Optional<UserAccount> retrievedOpt = userAccountRepository.findByEmailIgnoreCase("ENGINEER@stocklock.io");

        assertThat(saved.getId()).isNotNull();
        assertThat(retrievedOpt).isPresent();

        UserAccount retrieved = retrievedOpt.get();
        assertThat(retrieved.getId()).isEqualTo(saved.getId());
        assertThat(retrieved.getEmail()).isEqualTo("engineer@stocklock.io");
        assertThat(retrieved.getRole()).isEqualTo(UserRole.SELLER);
        assertThat(retrieved.getFullName()).isEqualTo("Senior Engineer");
        assertThat(retrieved.isEnabled()).isTrue();
        assertThat(retrieved.getCreatedAt()).isNotNull();
        assertThat(retrieved.getUpdatedAt()).isNotNull();

        assertThat(userAccountRepository.existsByEmailIgnoreCase("engineer@stocklock.io")).isTrue();
        assertThat(userAccountRepository.existsByEmailIgnoreCase("nonexistent@stocklock.io")).isFalse();
    }
}
