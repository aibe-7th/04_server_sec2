package org.example.secadv.user;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import lombok.Getter;

@Getter
public class CustomUserDetails implements UserDetails {

    private final Long id;
    private final UUID uuid;
    private final String username;
    private final String password;
    private final String nickname;
    private final boolean enabled;
    private final List<SimpleGrantedAuthority> authorities;

    public CustomUserDetails(UserAccount account) {
        this.id = account.getId();
        this.uuid = account.getUuid();
        this.username = account.getUsername();
        this.password = account.getPassword();
        this.nickname = account.getNickname();
        this.enabled = account.isEnabled();
        this.authorities = account.getRoles().stream()
                .map(role -> new SimpleGrantedAuthority(role.key()))
                .collect(Collectors.toList());
    }

    @Override
    public List<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }
}
