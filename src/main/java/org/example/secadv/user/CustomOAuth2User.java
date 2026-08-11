package org.example.secadv.user;

import java.util.Map;

import org.springframework.security.oauth2.core.user.OAuth2User;

public class CustomOAuth2User extends CustomUserDetails implements OAuth2User {

    private final Map<String, Object> attributes;

    public CustomOAuth2User(UserAccount account, Map<String, Object> attributes) {
        super(account);
        this.attributes = attributes;
    }

    @Override
    public Map<String, Object> getAttributes() {
        return attributes;
    }

    @Override
    public String getName() {
        return String.valueOf(getId());
    }
}
