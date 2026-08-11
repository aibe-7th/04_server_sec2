package org.example.secadv.user;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface UserAccountRepository extends JpaRepository<UserAccount, Long> {

    Optional<UserAccount> findByUsername(String username);

    Optional<UserAccount> findByUuid(UUID uuid);

    boolean existsByUsername(String username);

    Optional<UserAccount> findByProviderAndProviderId(AuthProvider provider, String providerId);

    Optional<UserAccount> findByUsernameAndProvider(String username, AuthProvider provider);
}
