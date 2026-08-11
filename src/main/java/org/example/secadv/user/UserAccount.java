package org.example.secadv.user;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.Collections;

import org.example.secadv.common.BaseTimeEntity;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(
        name = "user_account",
        uniqueConstraints = @UniqueConstraint(columnNames = {"provider", "provider_id"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Builder
public class UserAccount extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false, unique = true)
    private UUID uuid;

    @Column(nullable = false, unique = true)
    private String username;

    private String password;

    @Column(nullable = false)
    private String nickname;

    private String email;

    @Column(nullable = false)
    private boolean enabled;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AuthProvider provider = AuthProvider.LOCAL;

    private String providerId;

    @Builder.Default
    @ElementCollection(fetch = jakarta.persistence.FetchType.EAGER)
    @CollectionTable(
            name = "user_account_roles",
            joinColumns = @JoinColumn(name = "user_account_id"))
    @Enumerated(EnumType.STRING)
    private Set<Role> roles = new HashSet<>();

    public static UserAccount register(String username, String encodedPassword, String nickname) {
        UserAccount userAccount = UserAccount.builder()
                .uuid(UUID.randomUUID())
                .username(username)
                .password(encodedPassword)
                .nickname(nickname)
                .enabled(true)
                .provider(AuthProvider.LOCAL)
                .build();
        userAccount.roles.add(Role.USER);
        return userAccount;
    }

    public static UserAccount registerSocial(AuthProvider provider, String providerId, String nickname, String email) {
        UserAccount userAccount = UserAccount.builder()
                .uuid(UUID.randomUUID())
                .username(provider.name().toLowerCase() + "_" + providerId)
                .password(null)
                .nickname(nickname)
                .email(email)
                .enabled(true)
                .provider(provider)
                .providerId(providerId)
                .build();
        userAccount.roles.add(Role.USER);
        return userAccount;
    }

    public void withdraw() {
        this.enabled = false;
    }

    public void changeNickname(String nickname) {
        this.nickname = nickname;
    }

    public void changePassword(String encodedPassword) {
        this.password = encodedPassword;
    }

    public void updateFromSocial(String nickname) {
        this.nickname = nickname;
    }

    public Set<Role> getRoles() {
        return Collections.unmodifiableSet(roles);
    }
}
