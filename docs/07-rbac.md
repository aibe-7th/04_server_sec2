# STEP 07. 경로 단위 인가(RBAC)

## 목표
- RBAC(역할 기반 접근 제어)의 개념과, 권한을 사용자에게 직접 붙이지 않고 역할이라는 중간 계층을 두는 이유를 이해한다.
- Spring Security에서 역할과 권한이 사실 같은 타입(`GrantedAuthority`)이라는 것과 `ROLE_` 접두사의 의미를 이해한다.
- `SecurityConfig`에 `SecurityFilterChain`을 작성해 경로별 인가 정책, 폼 로그인, 로그아웃, 예외 처리를 한곳에 모은다.
- Deny by Default 원칙과 규칙 선언 순서(구체적인 경로 먼저, `anyRequest()`는 마지막)를 익힌다.
- 로그인/역할에 따라 접근 결과가 달라지는 것을 브라우저로 직접 확인한다.

## 사전 조건
- STEP 02~06을 통해 `UserAccount`, `Role`, `CustomUserDetails`, `CustomUserDetailsService`, `InitialDataLoader`(admin 계정 시딩), 회원 가입/조회/수정/탈퇴 기능, 공통 레이아웃(`fragments/layout.html`)과 `app.css`가 완성돼 있다.
- STEP 03에서 `config.SecurityConfig`에 `PasswordEncoder` 빈만 등록해뒀다. `SecurityFilterChain`은 이번 STEP에서 처음 작성한다.
- STEP 08~09에서 게시판(`board.Board`, `/boards` 경로)을 만든다. 아직 컨트롤러는 없지만, 경로 정책은 이번 STEP에서 미리 확정해둔다. `/boards` 관련 컨트롤러가 없어도 `SecurityFilterChain`에 규칙을 선언하는 데는 문제가 없다.

## 이번 단계에서 만드는 파일

| 경로 | 설명 |
| --- | --- |
| `src/main/java/org/example/secadv/config/SecurityConfig.java` | `SecurityFilterChain` 전체 설정(경로 인가, 폼 로그인, 로그아웃, 예외 처리, H2 콘솔 예외) |
| `src/main/java/org/example/secadv/user/ErrorPageController.java` | `/error/403` 요청을 받아 403 템플릿을 보여주는 컨트롤러 |
| `src/main/resources/templates/error/403.html` | 접근 거부 안내 페이지 |

## 1. RBAC: 역할이라는 중간 계층

권한을 사용자 한 명 한 명에게 직접 붙이면, 사용자가 늘어날수록 관리할 항목이 폭발적으로 늘어난다. RBAC(Role-Based Access Control)은 사용자와 권한 사이에 **역할(Role)**이라는 중간 계층을 둔다. 사용자는 역할에 소속되고, 역할은 권한 집합을 가진다. 어떤 사용자의 직무가 바뀌면 역할만 교체하면 되고, 사용자가 아무리 늘어나도 역할의 개수는 그대로다.

```mermaid
flowchart LR
    U[사용자] --> R1[역할: USER]
    U --> R2[역할: ADMIN]
    R1 --> P1[권한: 게시판 조회/작성 경로]
    R2 --> P2[권한: 관리자 경로]
```

## 2. 역할과 권한은 같은 타입이다

Spring Security에는 "역할" 전용 타입이 따로 없다. 역할이든 세밀한 권한 문자열이든 전부 `GrantedAuthority` 인터페이스로 표현된다. 관례상 `ROLE_` 접두사가 붙은 문자열을 역할로 취급할 뿐이다.

`hasRole("ADMIN")`을 쓰면 Spring Security는 내부에서 `ROLE_` 접두사를 자동으로 붙여 `hasAuthority("ROLE_ADMIN")`으로 위임한다. STEP 02에서 `Role.key()`를 `"ROLE_" + name()`으로 정의해둔 이유가 바로 이것이다. `UserAccount`가 가진 `Role.ADMIN`을 권한 문자열로 변환할 때 `key()`를 쓰면, `hasRole("ADMIN")` 검사와 정확히 맞아떨어지는 `"ROLE_ADMIN"` 문자열이 만들어진다.

| 표현 | 의미 |
| --- | --- |
| `hasRole("ADMIN")` | 내부적으로 `"ROLE_ADMIN"` 권한이 있는지 확인한다. 접두사를 코드에 쓰지 않는다. |
| `hasAuthority("ROLE_ADMIN")` | 위와 결과는 같지만 접두사를 직접 쓴다. `hasRole`의 축약 없는 형태다. |
| `hasAuthority("boards:write")` | `ROLE_` 접두사 규칙과 무관한, 세밀한 권한 문자열을 직접 검사할 때 쓰는 방식이다. |

이번 실습은 `USER`, `ADMIN` 두 개의 역할만 쓰고 `hasRole(...)`을 사용한다. `boards:write` 같은 세밀한 권한 문자열 설계는 이 실습의 범위 밖이다.

## 3. 이 실습의 역할 구조

- `USER`, `ADMIN` 두 역할만 존재한다.
- 회원 가입 시 기본으로 `USER` 역할이 부여된다(STEP 05).
- `ADMIN`은 관리자 전용 경로(`/admin/**`)에만 쓰인다. STEP 04의 `InitialDataLoader`가 admin 계정을 미리 시딩해뒀다.

## 4. 경로별 인가 정책

위에서부터 순서대로 평가되는 최종 정책이다.

| 경로 | 정책 |
| --- | --- |
| `/css/**` | permitAll |
| `/`, `/login`, `/signup`, `/error/**`, `/h2-console/**` | permitAll |
| `GET /boards`, `GET /boards/{id}` | permitAll |
| `/admin/**` | hasRole("ADMIN") |
| `/user-accounts/**` | authenticated |
| anyRequest | authenticated |

`/signup`이 `permitAll`이 아니면, 계정이 있어야 로그인할 수 있고 로그인해야 접근할 수 있는데 회원 가입은 계정이 없는 사람을 위한 기능이라는 모순이 생긴다. 그래서 회원 가입 관련 경로는 반드시 열어둬야 한다.

## 5. `SecurityConfig` 전체 코드

```java
package org.example.secadv.config;

import java.util.HashMap;
import java.util.Map;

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
public class SecurityConfig {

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

`accessDeniedPage("/error/403")` 대신 `AccessDeniedHandler`를 직접 구현할 수도 있지만, 이번 실습에서는 경로 하나만 지정하면 되므로 더 짧은 `accessDeniedPage`를 쓴다. 이 경로로 들어오는 요청을 처리할 컨트롤러가 필요하다.

```java
package org.example.secadv.user;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;

@Controller
public class ErrorPageController {

    @ResponseStatus(HttpStatus.FORBIDDEN)
    @RequestMapping("/error/403")
    public String forbidden() {
        return "error/403";
    }
}
```

여기서 `@GetMapping`이 아니라 **`@RequestMapping`**을 쓴 이유가 중요하다. `accessDeniedPage(...)`는 리다이렉트가 아니라 원본 요청을 그대로 **forward**한다. 즉 `POST /boards/{id}/delete`가 거부되면 HTTP 메서드가 POST인 채로 `/error/403`에 도달한다. 이때 핸들러가 GET만 받으면 403 화면 대신 `405 Method Not Allowed`가 응답된다. 인가는 정상적으로 막혔는데 화면만 엉뚱하게 나오는 셈이라 원인을 찾기 어렵다.

`@ResponseStatus(HttpStatus.FORBIDDEN)`은 forward 과정에서 상태 코드가 200으로 덮이지 않도록 403을 명시적으로 고정한다.

```html
<!DOCTYPE html>
<html xmlns:th="http://www.thymeleaf.org">
<head>
    <meta charset="UTF-8">
    <title>접근 거부</title>
    <div th:replace="~{fragments/layout :: head-css}"></div>
</head>
<body>
<nav th:replace="~{fragments/layout :: nav}"></nav>
<div class="stack">
    <h1>접근 권한이 없습니다</h1>
    <p>이 페이지에 접근할 권한이 없습니다. 관리자 계정으로 로그인했는지 확인해주세요.</p>
    <a th:href="@{/boards}">게시판으로 돌아가기</a>
</div>
</body>
</html>
```

### H2 콘솔 관련 예외 설정에 대한 경고

`/h2-console/**`를 `permitAll`로 열고, `csrf().ignoringRequestMatchers("/h2-console/**")`로 CSRF 검사를 빼고, `headers().frameOptions().sameOrigin()`으로 프레임 사용을 허용하는 세 가지 설정은 **오직 개발 중에 H2 콘솔을 브라우저에서 열어보기 위한 편의 설정**이다. H2 콘솔 자체를 운영 환경에 배포하지 않는 것이 원칙이며, 만약 잘못 배포된다면 이 설정들은 보안 구멍이 된다. 실습이 끝나고 실제 서비스로 발전시킬 때는 H2 콘솔 관련 설정을 전부 제거해야 한다.

## 6. 규칙 선언 순서: 구체적인 것부터, `anyRequest()`는 마지막

`authorizeHttpRequests`에 등록한 규칙은 **위에서부터 순서대로** 평가되고, 먼저 매칭되는 규칙이 적용된다. 그래서 `/boards`, `/boards/{id}`처럼 구체적인 경로는 위쪽에, `/admin/**`, `/user-accounts/**`처럼 넓은 패턴은 그다음에, 나머지 전부를 받는 `anyRequest()`는 반드시 맨 마지막에 와야 한다. 순서를 바꾸면 의도와 다른 규칙이 먼저 매칭돼버릴 수 있다.

## 7. Deny by Default

`anyRequest().authenticated()`를 마지막에 두면, 지금까지 명시적으로 규칙을 정하지 않은 모든 경로는 기본적으로 "로그인해야 접근 가능"으로 막힌다. 이렇게 해두면 STEP 08~09에서 새로운 경로(`/boards/new`, `/boards/{id}/edit` 등)를 추가하더라도, 별도로 규칙을 추가하지 않는 이상 자동으로 로그인이 필요한 경로가 된다. 실수로 규칙을 빠뜨려서 보호되지 않은 경로가 생기는 사고를 방지하는 안전망이다.

## 8. 인가 정책을 한곳에 모으는 이유

`SecurityFilterChain`에 모든 경로의 인가 규칙을 모아두면, 애플리케이션 전체의 접근 정책을 한 파일만 보고 파악할 수 있다. 컨트롤러 메서드마다 흩어진 접근 제어 코드를 찾아다닐 필요가 없다.

Spring Security는 컨트롤러나 서비스 메서드에 `@PreAuthorize`를 붙여 메서드 단위로 인가를 검사하는 방식(메서드 시큐리티)도 지원한다. 세밀한 조건(예: "게시글 작성자 본인만")을 표현할 때 유용하지만, 이번 실습에서는 경로 단위의 `SecurityFilterChain` 설정만 쓰고 메서드 시큐리티는 다루지 않는다. 작성자 검증처럼 더 세밀한 규칙은 STEP 09에서 서비스 계층 코드로 직접 처리한다.

## 동작 확인

1. 애플리케이션을 실행한다.
2. 로그아웃 상태에서 브라우저로 `http://localhost:8080/user-accounts/me`에 접속한다. 로그인 페이지(`/login`)로 리다이렉트되는지 확인한다.
3. STEP 05에서 만든 일반 회원 계정으로 로그인한 뒤 `http://localhost:8080/admin/user-accounts`에 접속한다. `/error/403` 페이지로 이동하며 접근 거부 안내가 보이는지 확인한다.
4. 로그아웃 후 admin 계정으로 로그인한 뒤 같은 주소로 접속한다. 정상적으로 페이지가 열리는지 확인한다.
5. 로그아웃 상태에서 `http://localhost:8080/h2-console`에 접속해 여전히 콘솔이 열리는지(프레임이 깨지지 않는지) 확인한다.
6. `http://localhost:8080/boards`는 로그아웃 상태에서도 접속되는지 확인한다(아직 컨트롤러가 없다면 STEP 08 이후에 다시 확인한다).

## 정리

- RBAC은 사용자와 권한 사이에 역할을 두어, 역할 수는 고정한 채로 사용자 수가 늘어나도 관리 부담이 커지지 않게 한다.
- Spring Security에서 역할과 권한은 둘 다 `GrantedAuthority`이며, `ROLE_` 접두사가 붙으면 관례상 역할로 취급된다. `hasRole`은 이 접두사를 자동으로 붙여준다.
- `SecurityFilterChain`의 `authorizeHttpRequests`는 위에서부터 순서대로 평가되므로, 구체적인 경로를 먼저 선언하고 `anyRequest()`를 마지막에 둔다.
- `anyRequest().authenticated()`가 Deny by Default 원칙의 최종 안전망 역할을 하며, 새로 추가되는 경로도 자동으로 보호한다.
- H2 콘솔 관련 CSRF/프레임 예외는 개발 편의용이며 운영 환경에서는 제거해야 한다.

## 다음 단계
- [STEP 08. 게시판 CRUD와 작성자 매핑](./08-board-crud.md)
