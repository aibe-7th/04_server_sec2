package org.example.secadv.user;

import java.util.Map;

import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CustomOAuth2UserService extends DefaultOAuth2UserService {

    private final UserAccountRepository userAccountRepository;

    @Override
    @Transactional
    public OAuth2User loadUser(OAuth2UserRequest userRequest) throws OAuth2AuthenticationException {
        OAuth2User oAuth2User = super.loadUser(userRequest);
        String registrationId = userRequest.getClientRegistration().getRegistrationId();
        Map<String, Object> attributes = oAuth2User.getAttributes();

        String providerId;
        String nickname;
        String email;

        switch (registrationId) {
            case "google" -> {
                providerId = String.valueOf(attributes.get("sub"));
                nickname = String.valueOf(attributes.getOrDefault("name", "구글 사용자"));
                email = (String) attributes.get("email");
            }
            case "kakao" -> {
                providerId = String.valueOf(attributes.get("id"));
                Map<String, Object> kakaoAccount = asMap(attributes.get("kakao_account"));
                Map<String, Object> profile = asMap(kakaoAccount.get("profile"));
                nickname = String.valueOf(profile.getOrDefault("nickname", "카카오 사용자"));
                email = (String) kakaoAccount.get("email");
            }
            default -> throw new OAuth2AuthenticationException(
                    new OAuth2Error("unsupported_provider"),
                    "지원하지 않는 소셜 로그인 제공자입니다: " + registrationId
            );
        }

        if (providerId == null || providerId.isBlank() || "null".equals(providerId)) {
            throw new OAuth2AuthenticationException(
                    new OAuth2Error("missing_provider_id"),
                    "제공자로부터 사용자 고유 ID를 받지 못했습니다."
            );
        }

        AuthProvider provider = AuthProvider.valueOf(registrationId.toUpperCase());

        UserAccount userAccount = userAccountRepository.findByProviderAndProviderId(provider, providerId)
                .map(existing -> {
                    existing.updateFromSocial(nickname);
                    return existing;
                })
                .orElseGet(() -> userAccountRepository.save(
                        UserAccount.registerSocial(provider, providerId, nickname, email)
                ));

        return new CustomOAuth2User(userAccount, attributes);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> asMap(Object value) {
        if (value instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        return Map.of();
    }
}
