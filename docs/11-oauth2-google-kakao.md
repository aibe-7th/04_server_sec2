# STEP 11. Google·Kakao 소셜 로그인 연동

## 목표
- 구글·카카오 콘솔에 애플리케이션을 등록하고 `application.yaml`에 클라이언트 설정을 채운다.
- 소셜 회원을 표현하도록 `UserAccount`를 확장하고, `(provider, providerId)` 복합 식별자로 계정을 구분한다.
- 제공자마다 다른 사용자 정보 응답 구조를 `CustomOAuth2UserService`에서 파싱해 회원가입/갱신으로 연결한다.
- `CustomOAuth2User`가 `CustomUserDetails`를 상속해 principal 타입을 하나로 통합하는 이유를 이해한다.
- 실제 브라우저로 구글·카카오 로그인을 수행하고, 작성자 권한 검증이 소셜 계정에도 동일하게 동작하는지 확인한다.

## 사전 조건
- STEP 10에서 OAuth2의 개념(네 가지 역할, 인가 코드 그랜트, `state`, `registration`/`provider` 구조)을 이해했다.
- STEP 02~09의 회원/게시판/보안 설정이 모두 완성돼 있다.
- `build.gradle`의 `spring-boot-starter-security-oauth2-client`가 이미 선언돼 있다. 새로 추가할 의존성은 없다.

## 이번 단계에서 만드는 파일

| 경로 | 설명 |
| --- | --- |
| `src/main/java/org/example/secadv/user/AuthProvider.java` | 인증 제공자 구분(`LOCAL`, `GOOGLE`, `KAKAO`) |
| `src/main/java/org/example/secadv/user/CustomOAuth2User.java` | `CustomUserDetails`를 상속하고 `OAuth2User`를 구현하는 통합 principal |
| `src/main/java/org/example/secadv/user/CustomOAuth2UserService.java` | 제공자 응답 파싱, 소셜 회원 조회/가입/갱신 |
| `src/main/resources/application.yaml` | 구글·카카오 `registration`/`provider` 설정 추가 |

이 외에 기존 `UserAccount`, `UserAccountRepository`, `CustomUserDetailsService`, `config.SecurityConfig`, `login.html`을 이번 STEP에서 수정한다.

## 1. 사전 작업: 콘솔 설정

| 제공자 | 준비할 것 |
| --- | --- |
| Google Cloud Console | OAuth 클라이언트 ID(`xxxx.apps.googleusercontent.com`)와 시크릿을 발급받는다(시크릿은 자동 발급). 승인된 리디렉션 URI에 `http://localhost:8080/login/oauth2/code/google`을 등록한다. 동의 항목으로 이메일·프로필을 선택한다 |
| Kakao Developers | REST API 키를 `client-id`로 사용한다. 앱 설정에서 시크릿 값을 확인(발급)한다. Redirect URI에 `http://localhost:8080/login/oauth2/code/kakao`를 등록한다. 닉네임은 기본 제공 동의 항목이지만, 이메일은 비즈 앱으로 전환 후 검수를 통과해야 제공된다 |

두 리디렉션 URI 모두 STEP 10에서 본 `{baseUrl}/login/oauth2/code/{registrationId}` 패턴을 그대로 따른다.

## 2. `AuthProvider`

```java
package org.example.secadv.user;

public enum AuthProvider {
    LOCAL, GOOGLE, KAKAO
}
```

## 3. `UserAccount` 확장

소셜 회원을 표현하기 위해 `email`, `provider`, `providerId` 필드를 추가하고, 소셜 회원은 비밀번호가 없을 수 있으므로 `password`의 `nullable = false`를 제거한다. 같은 제공자 안에서 같은 `providerId`가 중복 가입되지 않도록 복합 유니크 제약을 건다.

```java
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
```

`registerSocial`이 만드는 `username`은 `"google_" + providerId`, `"kakao_" + providerId` 형태다. `providerId`만으로는 제공자 사이에서 값이 겹칠 수 있지만, 제공자 접두사를 붙이면 `username`의 유일성이 보장된다(자세한 이유는 5절).

## 4. `UserAccountRepository` 추가

```java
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
```

- `findByProviderAndProviderId` — 소셜 로그인 시 이미 가입된 회원인지 조회할 때 사용한다.
- `findByUsernameAndProvider` — 폼 로그인 전용 조회 진입점이다. 다음 절에서 이유를 설명한다.

## 5. 소셜 회원의 비밀번호 정책과 로그인 경로 분리

소셜 회원은 `password`가 `null`이다. 그런데 `DelegatingPasswordEncoder`(STEP 03에서 argon2·scrypt·bcrypt 세 인코더를 묶어 등록한 그 빈)는 비교 대상 값이 `null`이거나 `{argon2}` 같은 알고리즘 식별자 접두사가 없으면, 단순히 "비밀번호 불일치"로 처리하는 대신 `IllegalArgumentException` 등 예외를 던질 수 있다. 소셜 회원이 실수로 폼 로그인 경로를 타게 되면 이 예외가 터질 위험이 있다.

흔히 쓰는 임시방편은 소셜 회원에게 무작위 더미 비밀번호를 인코딩해서 채워 넣는 것이다. 하지만 이렇게 하면 "이 계정은 원래 비밀번호로 로그인할 수 없다"는 사실이 코드로 드러나지 않고, 더미 값이 왜 있는지 나중에 읽는 사람이 알기 어렵다. 이 실습에서는 대신 **로컬 계정 전용 조회 진입점**을 두어 폼 로그인 경로 자체를 소셜 회원과 분리한다.

```java
package org.example.secadv.user;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CustomUserDetailsService implements UserDetailsService {

    private final UserAccountRepository userAccountRepository;

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        UserAccount account = userAccountRepository.findByUsernameAndProvider(username, AuthProvider.LOCAL)
                .orElseThrow(() -> new UsernameNotFoundException("존재하지 않는 아이디입니다: " + username));
        return new CustomUserDetails(account);
    }
}
```

`findByUsername` 대신 `findByUsernameAndProvider(username, AuthProvider.LOCAL)`을 쓰면, 소셜 회원과 같은 `username`을 가진 계정이 존재하더라도(원칙적으로는 접두사 때문에 겹치지 않지만) 폼 로그인 경로는 애초에 `LOCAL` 계정만 조회 대상으로 삼는다. 소셜 회원은 이 경로에 도달할 수 없으므로 `null` 비밀번호 비교 자체가 일어나지 않는다.

## 6. 복합 식별자 `(provider, providerId)`

구글의 `sub`, 카카오의 `id`는 각각 그 제공자 **안에서만** 유일하다는 보장이 있을 뿐, 구글의 어떤 `sub` 값과 카카오의 어떤 `id` 값이 우연히 같은 문자열이 되는 것을 막아주지 않는다. 두 제공자를 동시에 지원하면서 `providerId`만으로 회원을 구분하면, 서로 다른 사람의 계정이 충돌할 가능성을 배제할 수 없다.

그래서 이 실습은 항상 `(provider, providerId)` 쌍으로 회원을 식별한다. DB 제약도 이 쌍에 복합 유니크로 걸려 있고(3절), `username`을 만들 때도 `registerSocial`에서 `provider.name().toLowerCase() + "_" + providerId`처럼 제공자 접두사를 붙여 애초에 충돌이 발생할 수 없게 만든다.

## 7. 이메일 기반 자동 계정 통합을 금지하는 이유

"이메일이 같으면 같은 사람이니 기존 계정에 자동으로 연결해주자"는 방식은 매력적으로 보이지만 **절대 자동으로 해서는 안 된다.** 문제는 인가 서버가 그 이메일의 소유권을 우리 대신 보증해주지 않을 수 있다는 데 있다. 예를 들어 어떤 제공자는 사용자가 자신의 프로필에 임의의 이메일 문자열을 등록하는 것을 막지 않는다. 이 경우 공격자가 피해자의 이메일 주소를 자신의 소셜 프로필에 등록하고 그 계정으로 로그인하면, "이메일이 같으니 같은 사람"이라고 판단하는 시스템은 공격자를 피해자의 기존 계정에 자동으로 연결해버린다. 이는 계정 탈취(account takeover)로 직결된다.

이 실습에서는 이메일이 같아도 자동으로 계정을 연결하지 않는다. `CustomOAuth2UserService`의 조회 기준은 오직 `(provider, providerId)`이며, 이메일이 일치한다는 이유만으로 기존 `LOCAL` 계정과 병합하는 로직은 두지 않는다. 계정 통합이 필요하다면, 이미 로그인된 상태의 사용자가 "계정 연동하기" 같은 명시적인 메뉴에서 본인 확인을 거친 뒤에만 이뤄져야 한다. 이 통합 플로우 자체는 이번 실습의 범위 밖이다.

## 8. `application.yaml` — 구글 설정

```yaml
spring:
  application:
    name: sec-adv
  security:
    oauth2:
      client:
        registration:
          google:
            client-id: ${GOOGLE_CLIENT_ID}
            client-secret: ${GOOGLE_CLIENT_SECRET}
            scope:
              - profile
              - email
```

구글은 내장 제공자라 `provider.google` 블록을 따로 쓰지 않아도 된다. `scope`에 `openid`를 넣지 않은 것은 의도적이다. `openid`를 포함하면 Spring Security가 이 registration을 OIDC 흐름으로 처리하게 되는데, 그러면 `id_token` 검증이 끼어들면서 카카오(순수 OAuth2, OIDC 미지원)와 처리 경로가 갈라진다. 이 실습은 STEP 10에서 정한 대로 `access_token`으로 프로필 API를 호출하는 순수 OAuth2 흐름으로 두 제공자를 동일하게 다루기 위해 `openid`를 빼둔다.

## 9. `application.yaml` — 카카오 설정

카카오는 내장 제공자가 아니므로 `registration`과 `provider`를 모두 채워야 한다.

```yaml
spring:
  application:
    name: sec-adv
  security:
    oauth2:
      client:
        registration:
          google:
            client-id: ${GOOGLE_CLIENT_ID}
            client-secret: ${GOOGLE_CLIENT_SECRET}
            scope:
              - profile
              - email
          kakao:
            client-id: ${KAKAO_CLIENT_ID}
            client-secret: ${KAKAO_CLIENT_SECRET}
            client-authentication-method: client_secret_post
            authorization-grant-type: authorization_code
            redirect-uri: "{baseUrl}/login/oauth2/code/{registrationId}"
            scope:
              - profile_nickname
            client-name: Kakao
        provider:
          kakao:
            authorization-uri: https://kauth.kakao.com/oauth/authorize
            token-uri: https://kauth.kakao.com/oauth/token
            user-info-uri: https://kapi.kakao.com/v2/user/me
            user-name-attribute: id
```

카카오를 연동할 때 특히 자주 놓치는 세 가지가 있다.

- **`client-authentication-method: client_secret_post`가 필수다.** 카카오 토큰 엔드포인트는 HTTP Basic 인증 방식을 지원하지 않는다. 이 속성을 생략하면 기본값(`client_secret_basic`)이 적용돼 토큰 교환이 `invalid_client` 오류로 실패한다.
- **`user-name-attribute: id`를 반드시 지정한다.** 카카오 사용자 정보 API 응답에서 최상위 `id` 필드가 그 회원의 고유 식별자다. 이 속성이 없으면 프레임워크가 `OAuth2User`의 이름을 어떤 속성에서 가져와야 할지 알 수 없어 오류가 난다.
- **`scope`는 `profile_nickname`만 요청한다.** 카카오 이메일 제공은 비즈 앱 전환과 검수를 통과해야 열리는 항목이라, 검수 전에 `account_email`을 요청하면 승인되지 않은 scope 오류가 난다.

## 10. 환경 변수 설정

`${GOOGLE_CLIENT_ID}` 같은 플레이스홀더는 실행 시점에 실제 값으로 채워져야 한다. 로컬 개발에서는 아래 중 편한 방법을 쓴다.

- IntelliJ 실행 구성(Run Configuration)의 Environment variables 항목에 `GOOGLE_CLIENT_ID=...;GOOGLE_CLIENT_SECRET=...;KAKAO_CLIENT_ID=...;KAKAO_CLIENT_SECRET=...`처럼 추가한다.
- 또는 셸에서 애플리케이션을 실행하기 전에 `export GOOGLE_CLIENT_ID=... GOOGLE_CLIENT_SECRET=... KAKAO_CLIENT_ID=... KAKAO_CLIENT_SECRET=...`로 값을 내보낸다.

어느 방법을 쓰든 실제 키 값은 저장소에 커밋하지 않는다.

## 11. 제공자별 응답 구조 차이

두 제공자가 내려주는 사용자 정보 응답은 구조가 다르다.

| 정보 | 구글 | 카카오 |
| --- | --- | --- |
| 고유 ID | `sub` | `id` (최상위) |
| 닉네임 | `name` | `kakao_account.profile.nickname` |
| 이메일 | `email` | `kakao_account.email` |

카카오는 닉네임과 이메일이 `kakao_account` 아래 중첩된 `Map` 구조 안에 있고, 그 안에서도 `profile.nickname`처럼 한 단계 더 들어가야 한다.

## 12. `CustomOAuth2User`

```java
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
```

### 상속으로 통합하는 이유

`CustomOAuth2User`가 `CustomUserDetails`를 상속하면, 기존에 작성해둔 `@AuthenticationPrincipal CustomUserDetails user` 컨트롤러 파라미터가 소셜 로그인 사용자에 대해서도 다형성 덕분에 그대로 캐스팅에 성공한다. `getAuthorities()`, `getId()`, `getNickname()` 등은 부모 클래스 `CustomUserDetails`가 이미 STEP 04에서 만들어둔 그대로 쓸 수 있어 재구현할 필요가 없다.

다른 방식과 비교하면 상속의 장점이 더 뚜렷해진다.

- **`instanceof` 분기**: 모든 컨트롤러에서 principal이 `CustomUserDetails`인지 `OAuth2User`인지 매번 검사하고 캐스팅해야 한다. 코드가 로그인 방식에 다시 종속된다.
- **공통 인터페이스로 분리**: `AppPrincipal` 같은 새 인터페이스를 만들고 두 클래스가 구현하게 할 수도 있지만, 기존 컨트롤러의 파라미터 타입(`CustomUserDetails`)을 전부 그 인터페이스로 바꿔야 해서 STEP 04~09에서 만든 코드를 다시 건드리게 된다.

상속을 쓰면 기존 코드를 한 줄도 고치지 않고 소셜 로그인을 끼워 넣을 수 있어 이 실습에서는 상속 방식을 택한다.

## 13. `CustomOAuth2UserService`

```java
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
```

- `providerId`가 없거나 빈 값이면 즉시 인증 실패로 거부한다. `(provider, providerId)`가 계정 동일성을 판단하는 유일한 기준이므로, 이 값이 없으면 회원을 식별할 방법이 없다.
- 닉네임이 비어 있으면 `"구글 사용자"`, `"카카오 사용자"` 같은 기본 표시명으로 대체한다. 닉네임 누락이 로그인 자체를 막을 이유는 아니다.
- 기존 회원을 갱신할 때는 `existing.updateFromSocial(nickname)`만 호출하고 별도로 `save()`를 부르지 않는다. `@Transactional` 메서드 안에서 조회한 영속 엔티티는 트랜잭션이 끝날 때 변경 감지(dirty checking)로 자동 반영된다.
- 신규 회원은 `UserAccount.registerSocial(...)`을 통해서만 만들어지며, 이 정적 팩토리는 항상 `Role.USER`만 부여한다. 이 경로에서 `ADMIN` 권한을 주는 코드는 절대 두지 않는다.
- 카카오의 `kakao_account`, `profile`처럼 중첩된 `Map` 캐스팅은 `asMap` private 메서드로 분리해, `switch` 분기 안의 코드가 캐스팅 잡음 없이 읽히게 했다.

## 14. `SecurityConfig` 최종 코드

STEP 07에서 완성한 `SecurityFilterChain`에 `oauth2Login`만 추가한다. 나머지 인가 규칙, 폼 로그인, 로그아웃, 예외 처리, H2 콘솔 예외는 그대로 유지한다.

```java
package org.example.secadv.config;

import java.util.HashMap;
import java.util.Map;

import org.example.secadv.user.CustomOAuth2UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.crypto.scrypt.SCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final CustomOAuth2UserService customOAuth2UserService;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/css/**").permitAll()
                .requestMatchers("/", "/login", "/signup", "/error/**", "/h2-console/**").permitAll()
                .requestMatchers(org.springframework.http.HttpMethod.GET, "/boards", "/boards/{id}").permitAll()
                .requestMatchers("/admin/**").hasRole("ADMIN")
                .requestMatchers("/user-accounts/**").authenticated()
                .anyRequest().authenticated()
            )
            .formLogin(form -> form
                .loginPage("/login")
                .loginProcessingUrl("/login")
                .defaultSuccessUrl("/boards")
                .failureUrl("/login?error")
                .permitAll()
            )
            .oauth2Login(oauth2 -> oauth2
                .loginPage("/login")
                .defaultSuccessUrl("/boards", true)
                .userInfoEndpoint(userInfo -> userInfo
                    .userService(customOAuth2UserService)
                )
            )
            .logout(logout -> logout
                .logoutUrl("/logout")
                .logoutSuccessUrl("/login?logout")
            )
            .exceptionHandling(exception -> exception
                .accessDeniedPage("/error/403")
            )
            // 개발 편의를 위한 H2 콘솔 예외 설정. 운영 환경에서는 반드시 제거한다.
            .csrf(csrf -> csrf.ignoringRequestMatchers("/h2-console/**"))
            .headers(headers -> headers.frameOptions(HeadersConfigurer.FrameOptionsConfig::sameOrigin));

        return http.build();
    }

    // STEP 03: 새로 저장하는 비밀번호에 사용할 알고리즘 식별자
    private static final String ENCODING_ID = "argon2";

    @Bean
    public PasswordEncoder passwordEncoder() {
        Map<String, PasswordEncoder> encoders = new HashMap<>();
        encoders.put("argon2", Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8());
        encoders.put("scrypt", SCryptPasswordEncoder.defaultsForSpringSecurity_v5_8());
        encoders.put("bcrypt", new BCryptPasswordEncoder());
        return new DelegatingPasswordEncoder(ENCODING_ID, encoders);
    }
}
```

## 15. OAuth2 필터 경로와 접근 규칙

`authorizeHttpRequests`에 손댈 곳은 없다. 커스텀 `GET /login`은 이미 `permitAll`로 열려 있어 소셜 버튼이 있는 로그인 화면도 그대로 보인다. `/oauth2/authorization/**`(인가 요청 시작)와 `/login/oauth2/code/**`(콜백 수신)는 `oauth2Login()` DSL이 등록하는 OAuth2 전용 필터가 `authorizeHttpRequests` 규칙보다 앞단에서 처리하므로, 이 두 경로를 위한 `permitAll` 규칙을 따로 추가할 필요가 없다.

## 16. `login.html`에 소셜 버튼 추가

STEP 05에서 만든 `login.html`의 폼 아래에 소셜 로그인 버튼을 추가한다. STEP 06에서 정의한 `row`, `actions` 클래스를 재사용하고, 비로그인 사용자에게만 보이도록 `sec:authorize="isAnonymous()"`로 감싼다.

```html
<div class="row" sec:authorize="isAnonymous()">
    <a th:href="@{/oauth2/authorization/google}">구글로 로그인</a>
    <a th:href="@{/oauth2/authorization/kakao}">카카오로 로그인</a>
</div>
```

`/oauth2/authorization/{registrationId}`는 STEP 10에서 본 프레임워크 기본 제공 경로다. `registrationId`가 `application.yaml`의 `registration` 키(`google`, `kakao`)와 정확히 같아야 링크가 올바른 제공자로 연결된다.

## 17. 자주 마주치는 오류

### 리다이렉트·콜백 관련

| 오류 | 원인 |
| --- | --- |
| `redirect_uri_mismatch` | 콘솔에 등록한 리디렉션 URI와 실제 요청 URI(스킴, 호스트, 포트, 경로)가 정확히 일치하지 않는다 |
| `KOE006` | 카카오 앱 설정에 Redirect URI가 등록돼 있지 않다 |
| `KOE205` | 요청한 scope가 카카오 콘솔에서 활성화돼 있지 않거나, OIDC가 비활성화된 상태에서 `openid` scope를 요청했다 |

### 클라이언트 인증·응답 파싱 관련

| 오류 | 원인 |
| --- | --- |
| `invalid_client` | `client-secret` 값이 콘솔과 다르거나, 인증 방식이 맞지 않는다. 카카오는 `client-authentication-method: client_secret_post`가 반드시 필요하다 |
| `missing_user_name_attribute` | `provider.kakao`에 `user-name-attribute: id`가 빠져 있다 |
| 이메일이 `null`로 들어옴 | 카카오는 이메일 제공에 비즈 앱 검수가 필요하다. 검수 전이라면 이메일 수집을 포기하거나, 가입 후 별도 입력 화면으로 유도해야 한다 |

## 18. 소셜 로그인 책임 분담

| 책임 | 담당 | 왜 필요한가 |
| --- | --- | --- |
| 인가 코드 그랜트 흐름 | 프레임워크(`spring-boot-starter-security-oauth2-client`) | `state` 생성·검증, 리다이렉트, 토큰 교환을 직접 구현하면 실수하기 쉬운 보안 로직이라 프레임워크에 위임한다 |
| 클라이언트 등록 | `application.yaml`의 `registration`/`provider` | 제공자별 자격 증명과 엔드포인트를 코드가 아니라 설정으로 분리해 환경별로 값을 바꿔 끼울 수 있게 한다 |
| 응답 속성 파싱 | `CustomOAuth2UserService` | 제공자마다 응답 구조가 달라(11절) 공통 로직으로 처리할 수 없는 부분이라 직접 작성해야 한다 |
| 통합 principal | `CustomOAuth2User` | 폼 로그인과 소셜 로그인의 principal 타입을 하나로 묶어 기존 컨트롤러 코드가 로그인 방식을 몰라도 되게 한다 |
| 계정 식별 | `(provider, providerId)` 유니크 제약 | 제공자 간 ID 충돌과 이메일 기반 자동 통합의 계정 탈취 위험을 원천적으로 차단한다 |

## 동작 확인

1. 환경 변수(`GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `KAKAO_CLIENT_ID`, `KAKAO_CLIENT_SECRET`)를 설정한 뒤 애플리케이션을 실행한다.
2. `http://localhost:8080/login`에서 "구글로 로그인" 버튼을 클릭한다. 구글 로그인 및 동의 화면을 거쳐 `/boards`로 돌아오는지 확인한다.
3. H2 콘솔(`http://localhost:8080/h2-console`)에서 `user_account` 테이블을 조회해 `provider=GOOGLE`인 행이 새로 생성됐는지 확인한다.
4. 내비게이션에 방금 로그인한 소셜 계정의 닉네임이 표시되는지 확인한다.
5. 이 계정으로 게시글을 하나 작성한 뒤, 다른 계정으로 로그인해 그 글의 수정/삭제 버튼이 보이지 않는지 확인한다(STEP 09의 작성자 권한 검증이 소셜 계정에도 동일하게 적용되는지 확인).
6. 로그아웃 후 "카카오로 로그인" 버튼으로 같은 절차(로그인 → `/boards` 도착 → `provider=KAKAO` 행 생성 → 닉네임 표시 → 작성자 권한 검증)를 반복한다.

## 정리

- `UserAccount`에 `email`, `provider`, `providerId`를 추가하고 `(provider, providerId)` 복합 유니크로 소셜 회원을 식별했다.
- 소셜 회원의 `null` 비밀번호 문제는 더미 값을 채우는 대신 `findByUsernameAndProvider`로 폼 로그인 조회 경로 자체를 분리해서 해결했다.
- 이메일이 같다는 이유만으로 계정을 자동 연결하면 계정 탈취로 이어질 수 있어, 이 실습은 이메일 기반 자동 통합을 하지 않는다.
- `CustomOAuth2UserService`가 구글·카카오의 서로 다른 응답 구조를 파싱해 `UserAccount`로 연결하고, `CustomOAuth2User`가 `CustomUserDetails`를 상속해 기존 컨트롤러 코드를 건드리지 않고 principal을 통합했다.
- `SecurityConfig`는 `formLogin`과 `oauth2Login`이 같은 로그인 화면과 성공 경로를 공유하도록 구성했다.

## 실습 마무리

STEP 01부터 STEP 11까지 관통하는 원칙은 몇 가지로 요약된다.

- **신뢰 경계는 항상 서버다.** 브라우저에 보이는 화면, 클라이언트가 보낸 값, 소셜 로그인 응답 어느 것도 그 자체로 신뢰하지 않는다. 검증과 결정은 항상 서버 쪽 코드(`SecurityFilterChain`, 서비스 계층)에서 이뤄진다.
- **화면 분기는 UX일 뿐, 인가가 아니다.** `sec:authorize`로 메뉴를 숨기는 것과 서버가 요청을 거부하는 것은 다른 층의 문제이며(STEP 06), 후자가 없으면 전자는 아무 의미가 없다.
- **인가는 두 층으로 나뉜다.** 어떤 URL에 누가 접근할 수 있는지는 `authorizeHttpRequests`의 경로 단위 규칙(STEP 07)이 담당하고, 어떤 데이터를 누가 변경할 수 있는지는 `Board.isAuthor(...)` 같은 데이터 단위 검증(STEP 09)이 담당한다. 둘 중 하나만으로는 충분하지 않다.
- **비밀번호와 시크릿은 코드 밖으로 뺀다.** 비밀번호는 해시로만 저장하고(STEP 03), 소셜 로그인의 `client-secret`은 코드가 아니라 환경 변수와 시크릿 매니저로 관리한다(STEP 10~11). 유출됐을 때의 유일한 올바른 대응은 재발급뿐이다.
- **회원을 식별하는 기준은 명시적으로 설계해야 한다.** `id`와 `uuid`를 구분해 쓰고(STEP 02), 소셜 회원은 `(provider, providerId)`로만 식별하며 이메일 같은 우연히 같을 수 있는 값으로 계정을 자동 연결하지 않는다.
