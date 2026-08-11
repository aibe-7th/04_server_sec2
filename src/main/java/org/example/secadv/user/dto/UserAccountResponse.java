package org.example.secadv.user.dto;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import org.example.secadv.user.Role;
import org.example.secadv.user.UserAccount;

public record UserAccountResponse(
        UUID uuid,
        String username,
        String nickname,
        Set<Role> roles,
        Instant createdAt
) {
    public static UserAccountResponse from(UserAccount account) {
        return new UserAccountResponse(
                account.getUuid(),
                account.getUsername(),
                account.getNickname(),
                account.getRoles(),
                account.getCreatedAt()
        );
    }
}
