# STEP 04. UserDetails로 DB 인증 연결하기

## 목표
- 로그인 요청이 어떤 경로를 거쳐 DB의 회원 정보에 닿는지 이해한다.
- `UserDetails`가 표현하는 신원 정보와 계정 상태 정보를 구분한다.
- `CustomUserDetails`, `CustomUserDetailsService`를 작성해 Security와 DB를 연결한다.
- 계정 열거(user enumeration) 공격을 막는 `hideUserNotFoundExceptions` 설정을 이해한다.

## 사전 조건
- STEP 03에서 `SecurityConfig`에 `PasswordEncoder` 빈이 등록돼 있다.
- `UserAccount`, `Role`, `UserAccountRepository`(STEP 02)가 완성돼 있다.

## 이번 단계에서 만드는 파일
| 경로 | 설명 |
| --- | --- |
| `src/main/java/org/example/secadv/user/CustomUserDetails.java` | `UserDetails` 구현체, 엔티티 값을 복사한 래퍼 |
| `src/main/java/org/example/secadv/user/CustomUserDetailsService.java` | `UserDetailsService` 구현체, DB 조회 담당 |
| `src/main/java/org/example/secadv/config/InitialDataLoader.java` | 초기 관리자 계정 1개를 넣는 `CommandLineRunner` |

## 1. 로그인 요청이 DB 회원에 닿기까지

```mermaid
flowchart LR
    A[로그인 폼 제출] --> B[DaoAuthenticationProvider]
    B --> C[CustomUserDetailsService.loadUserByUsername]
    C --> D[UserAccountRepository]
    D --> E[CustomUserDetails 반환]
    E --> B
```

`DaoAuthenticationProvider`는 로그인 시도가 들어오면 컨텍스트에 등록된 `UserDetailsService`에게 아이디로 사용자 조회를 위임하고, 돌아온 `UserDetails`의 비밀번호와 `PasswordEncoder.matches()`로 검증한다.

## 2. UserDetails가 표현하는 두 가지 정보

`UserDetails`는 "이 사용자가 누구인가(신원)"와 "지금 로그인이 허용되는 상태인가(상태)"를 함께 담는 인터페이스다.

| 구분 | 메서드 | 의미 |
| --- | --- | --- |
| 신원 | `getUsername()` | 로그인 아이디 |
| 신원 | `getPassword()` | 해시된 비밀번호 (검증용) |
| 신원 | `getAuthorities()` | 보유 권한 목록 (`ROLE_USER` 등) |
| 상태 | `isAccountNonExpired()` | 계정 만료 여부 |
| 상태 | `isAccountNonLocked()` | 계정 잠김 여부 |
| 상태 | `isCredentialsNonExpired()` | 비밀번호 만료 여부 |
| 상태 | `isEnabled()` | 계정 활성화 여부 |

## 3. 상태 메서드와 연결된 예외

`DaoAuthenticationProvider`는 상태 메서드가 `false`를 반환하면 각각 정해진 예외를 던지고 인증을 중단한다.

| 메서드 | false일 때 예외 | 이 실습에서의 값 |
| --- | --- | --- |
| `isAccountNonExpired()` | `AccountExpiredException` | 항상 `true` (계정 만료 개념을 다루지 않음) |
| `isAccountNonLocked()` | `LockedException` | 항상 `true` (계정 잠금 기능을 다루지 않음) |
| `isCredentialsNonExpired()` | `CredentialsExpiredException` | 항상 `true` (비밀번호 만료 정책을 다루지 않음) |
| `isEnabled()` | `DisabledException` | `UserAccount.enabled` 값을 그대로 반영 |

이 도메인에서는 회원 탈퇴가 `enabled = false`로만 처리(STEP 05)되기 때문에, 탈퇴한 회원이 로그인을 시도하면 `isEnabled()`가 `false`를 반환해 `DisabledException`으로 로그인이 차단된다.

## 4. CustomUserDetails

```java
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
```

클래스를 `final`로 선언하지 않고 생성자도 `public`으로 열어둔 이유는, STEP 11에서 `CustomOAuth2User`가 이 클래스를 상속해서 소셜 로그인 사용자도 같은 방식으로 다루기 때문이다.

## 5. 왜 엔티티가 아니라 래퍼 클래스를 쓰는가

- **의존성 분리**: `UserAccount`는 순수 도메인 엔티티로 남겨두고, Spring Security API(`UserDetails`, `GrantedAuthority`)에 대한 의존은 별도 클래스가 떠안게 해서 도메인이 프레임워크에 종속되지 않게 한다.
- **세션 안전성**: `UserDetails`는 로그인 성공 시 세션(`SecurityContext`)에 저장되는 객체다. 엔티티를 그대로 넣으면 세션이 유지되는 동안 영속성 컨텍스트 밖에서 지연 로딩 필드에 접근할 때 `LazyInitializationException`이 날 수 있다. 필요한 값만 복사해 담으면 이 문제가 원천적으로 차단된다.

## 6. CustomUserDetailsService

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
        UserAccount account = userAccountRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException("존재하지 않는 아이디입니다: " + username));
        return new CustomUserDetails(account);
    }
}
```

## 7. 빈 등록만으로 인증에 연결되는 이유

`SecurityConfig`에 이 둘을 연결하는 코드를 따로 작성하지 않아도 된다. 그 이유는 두 단계로 나뉜다.

1. Spring Boot는 `spring.security.user.*` 인메모리 계정을 `@ConditionalOnMissingBean(UserDetailsService.class)` 조건으로 자동 구성한다. `CustomUserDetailsService`가 빈으로 등록되는 순간 이 조건이 깨지면서 인메모리 계정 자동 구성이 물러난다.
2. `DaoAuthenticationProvider`는 컨텍스트에 등록된 `UserDetailsService`와 `PasswordEncoder`를 스스로 찾아서 사용하도록 Spring Boot Security 자동 구성이 이미 연결해준다.

그래서 `CustomUserDetailsService`와 `PasswordEncoder`를 빈으로 등록하는 것만으로, 로그인 시도가 자동으로 DB 조회 → 해시 비교 흐름을 타게 된다.

## 8. hideUserNotFoundExceptions

`DaoAuthenticationProvider`의 `hideUserNotFoundExceptions` 속성은 기본값이 `true`다. 아이디가 존재하지 않는 경우(`UsernameNotFoundException`)와 비밀번호가 틀린 경우를 모두 동일한 `BadCredentialsException`으로 통일해서 클라이언트에 보여준다.

이 설정을 끄면 "아이디가 없습니다"와 "비밀번호가 틀렸습니다"를 서로 다른 메시지로 노출하게 되는데, 공격자가 이 차이를 이용해 어떤 아이디가 실제로 존재하는지 하나씩 확인(계정 열거)할 수 있게 된다. 이 실습에서는 기본값을 그대로 두고 끄지 않는다.

## 9. application.yaml 정리

`CustomUserDetailsService`가 인증을 넘겨받으므로, STEP 01에서 넣어둔 임시 인메모리 계정 설정을 제거한다.

```yaml
# 아래 블록을 application.yaml에서 삭제한다
# spring:
#   security:
#     user:
#       name: ...
#       password: ...
#       roles: ...
```

## 10. 아직 로그인할 계정이 없다

`CustomUserDetailsService`는 `UserAccountRepository`에서 회원을 조회하지만, 지금까지는 DB에 회원을 저장하는 기능(회원가입)을 만들지 않았다. 그래서 이 상태로는 로그인할 수 있는 계정이 하나도 없다. 회원가입 기능은 STEP 05에서 만든다.

아직 DB에는 회원이 한 명도 없으므로 로그인할 계정 자체가 없다. 아래 `CommandLineRunner`로 초기 관리자 계정을 하나 넣어둔다. `admin`/`admin1234` 계정에 `ADMIN`, `USER` 권한을 모두 부여하며, STEP 06의 관리자 메뉴 확인과 STEP 07의 `/admin/**` 경로 인가 확인에 사용하므로 건너뛰지 않는다. (`ddl-auto: create-drop`이라 앱을 재시작할 때마다 DB가 비워지고 다시 시딩된다.)

```java
package org.example.secadv.config;

import java.util.Set;

import org.example.secadv.user.Role;
import org.example.secadv.user.UserAccount;
import org.example.secadv.user.UserAccountRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class InitialDataLoader implements CommandLineRunner {

    private final UserAccountRepository userAccountRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) {
        if (userAccountRepository.existsByUsername("admin")) {
            return;
        }
        UserAccount admin = UserAccount.register(
                "admin",
                passwordEncoder.encode("admin1234"),
                "관리자"
        );
        admin.getRoles().addAll(Set.of(Role.ADMIN, Role.USER));
        userAccountRepository.save(admin);
    }
}
```

> `UserAccount.getRoles()`가 `Collections.unmodifiableSet(...)`을 반환하도록 설계했다면(STEP 02), 위 코드 대신 `register()` 시점에 역할을 함께 채워주는 정적 팩토리 오버로드나 별도 상태 변경 메서드가 필요할 수 있다. STEP 02에서 만든 `UserAccount` 구현에 맞춰 조정한다.

## 동작 확인
- `application.yaml`에서 임시 계정 블록을 지운 뒤 앱을 기동한다.
- 앱 기동 로그에 에러가 없는지 확인하고 H2 콘솔(`/h2-console`)에서 `USER_ACCOUNT`, `USER_ACCOUNT_ROLES` 테이블에 `admin` 행이 생성됐는지 확인한다.
- `/login`에서 `admin` / `admin1234`로 로그인이 되는지 확인한다. (로그인 폼은 아직 Security 기본 폼이다. 커스텀 로그인 화면은 STEP 05에서 만든다.)

## 정리
- 로그인 요청은 `DaoAuthenticationProvider` → `CustomUserDetailsService` → `UserAccountRepository` 순서로 DB에 닿는다.
- `UserDetails`는 신원 정보와 계정 상태 정보를 함께 표현하며, 상태 메서드가 `false`면 각각 정해진 예외로 로그인이 막힌다.
- 엔티티를 세션에 직접 담지 않고 값만 복사한 `CustomUserDetails`를 사용해 `LazyInitializationException`과 도메인-프레임워크 결합을 피한다.
- `hideUserNotFoundExceptions`(기본 `true`)는 계정 열거 공격을 막아주므로 끄지 않는다.

## 다음 단계
- [STEP 05. 회원 가입과 회원 CRUD·논리 삭제](./05-signup-and-crud.md)
