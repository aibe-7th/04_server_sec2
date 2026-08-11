# STEP 10. OAuth2 원리와 클라이언트 구성

## 목표
- 비밀번호를 그대로 다른 서비스에 넘기는 방식이 왜 위험한지 구체적인 시나리오로 이해한다.
- OAuth2의 네 가지 역할과 인가 코드 그랜트(Authorization Code Grant) 흐름을 이해한다.
- `state`가 로그인 CSRF를, PKCE가 인가 코드 탈취를 각각 어떻게 막는지 구분한다.
- `application.yaml`의 `registration`/`provider` 구조와 `SecurityConfig`의 `oauth2Login` 설정 위치를 이해한다.
- `UserDetails`와 `OAuth2User`가 서로 다른 타입이라 생기는 문제를 미리 파악해둔다(실제 해결은 STEP 11).

## 사전 조건
- STEP 02~09를 통해 회원 가입/CRUD, 커스텀 로그인 폼(`login.html`), `CustomUserDetails`/`CustomUserDetailsService`, `SecurityConfig`의 `SecurityFilterChain`(경로 인가 + `formLogin` + `logout` + `exceptionHandling`), 게시판 CRUD와 작성자 권한 검증이 모두 완성돼 있다.
- `build.gradle`에는 `implementation 'org.springframework.boot:spring-boot-starter-security-oauth2-client'`가 이미 선언돼 있다. Spring Boot 4.x는 `spring-boot-starter-oauth2-client`가 아니라 이 이름을 쓴다. 이번 STEP에서 새로 추가할 의존성은 없다.
- 이 STEP은 개념과 설정 구조를 이해하는 단계다. 실제 구글·카카오 콘솔 등록과 로그인 동작 확인은 STEP 11에서 한다.

## 이번 단계에서 만드는 파일
이번 STEP은 새 파일을 만들지 않는다. 개념을 정리하고, STEP 11에서 채워 넣을 `SecurityConfig`의 `oauth2Login` 조각과 `application.yaml`의 `registration`/`provider` 구조를 미리 살펴본다.

## 1. 비밀번호를 통째로 넘기면 생기는 문제

우리 서비스에 "다른 이메일 서비스의 받은편지함을 대신 읽어서 보여주는" 기능을 추가한다고 하자. 가장 단순한 방법은 사용자에게 그 이메일 서비스의 아이디와 비밀번호를 직접 입력받아 우리 서버가 그 자격으로 로그인하는 것이다. 이 방식은 세 가지 문제를 동시에 안고 있다.

- **전체 권한 유출**: 우리 서버가 침해당하면, 저장해둔 비밀번호로 메일 읽기뿐 아니라 삭제·전송·설정 변경까지 그 계정으로 할 수 있는 모든 일이 그대로 노출된다.
- **권한 범위를 제한할 수 없다**: "읽기만 허용"처럼 필요한 만큼만 권한을 주는 것이 불가능하다. 비밀번호는 전부 아니면 전무(all-or-nothing)다.
- **개별 연동만 끊을 수 없다**: 이 기능만 해지하고 싶어도 방법이 없다. 유일한 대응은 이메일 서비스의 비밀번호 자체를 바꾸는 것인데, 그러면 다른 곳에서 쓰던 로그인도 전부 끊긴다.

## 2. OAuth2의 해법

> OAuth2는 비밀번호를 넘기지 않고도, 필요한 권한(scope)만 담긴 토큰을 대신 발급받을 수 있게 하는 표준이다. 비밀번호는 오직 권한을 가진 제공자(구글, 카카오 등)의 화면에서만 입력되고, 우리 서버는 그 값을 보지도 저장하지도 않는다. 토큰이 유출되더라도 피해 범위는 그 토큰에 담긴 scope로 제한되고, 사용자는 제공자 화면에서 이 연동 하나만 골라 해지할 수 있다.

## 3. OAuth2의 네 가지 역할

| 역할 | 이번 실습에서 | 설명 |
| --- | --- | --- |
| Resource Owner | 사용자 | 자신의 자원에 접근할 권한을 누구에게 얼마나 줄지 동의 화면에서 결정한다 |
| Client | 우리 Spring Boot 앱 | 사용자를 대신해 자원에 접근하려는 애플리케이션. 사용자의 비밀번호를 전혀 알지 못한다 |
| Authorization Server | 구글, 카카오의 인증 서버 | 로그인을 처리하고 동의를 받아 토큰을 발급한다 |
| Resource Server | 구글, 카카오의 프로필 API | 발급된 `access_token`이 유효한지만 확인하고 자원(프로필 정보)을 내준다 |

## 4. 인가 코드 그랜트 흐름

이 실습에서 쓰는 방식은 네 가지 그랜트 타입 중 **인가 코드 그랜트(Authorization Code Grant)**다.

```mermaid
sequenceDiagram
    participant U as 사용자
    participant C as Client (Spring Boot)
    participant A as Authorization Server
    participant R as Resource Server

    U->>C: 소셜 로그인 요청
    C->>A: 인가 요청 (리다이렉트)
    U->>A: 로그인 및 scope 동의
    A->>C: code 반환 (리다이렉트)
    C->>A: code로 access_token 교환 (백채널)
    C->>R: access_token으로 프로필 조회
```

## 5. 왜 토큰이 아니라 `code`를 먼저 받는가

리다이렉트 URL은 브라우저 히스토리, 서버 접근 로그, 다른 사이트로 이동할 때의 `Referer` 헤더 등 여러 경로로 노출될 수 있다. 만약 이 리다이렉트에 `access_token`이 실려 있다면 노출되는 것이 곧 계정 탈취로 이어진다.

인가 코드 그랜트는 브라우저를 거치는 리다이렉트에는 **일회성이고 단독으로는 쓸모없는 `code`**만 흘려보낸다. 실제 `access_token` 교환은 브라우저를 거치지 않는 **서버 대 서버 백채널**에서, `client_secret`으로 클라이언트 신원을 증명한 뒤 이뤄진다. `code`가 노출되더라도 `client_secret` 없이는 토큰으로 바꿀 수 없다.

## 6. `client_secret`과 PKCE `code_verifier`

| 구분 | `client_secret` | PKCE `code_verifier` |
| --- | --- | --- |
| 막는 위험 | `code`를 가로챈 제3자가 토큰으로 교환하는 것 (클라이언트 자체를 인증) | 같은 기기·같은 요청 흐름 안에서 `code`가 가로채졌을 때, 요청을 시작한 클라이언트가 맞는지 증명 |
| 주 사용 대상 | 서버처럼 비밀을 안전하게 보관할 수 있는 컨피덴셜(confidential) 클라이언트 | 모바일 앱, SPA처럼 비밀을 안전하게 보관할 수 없는 퍼블릭(public) 클라이언트 |

목적이 다르기 때문에 둘을 함께 쓸 수도 있다. `client_secret`은 인가 코드 흐름 자체의 필수 요소가 아니라, 클라이언트가 비밀을 안전하게 보관할 수 있을 때 추가되는 인증 수단이다. 이번 실습의 Spring Boot 서버는 비밀을 안전하게 보관할 수 있는 컨피덴셜 클라이언트이므로 `client_secret`을 쓴다.

## 7. `state`로 막는 로그인 CSRF

공격자가 자신의 계정으로 받은 인가 콜백 URL을 피해자에게 클릭하게 만들면, 피해자의 브라우저가 공격자의 소셜 계정으로 로그인돼버릴 수 있다(로그인 CSRF). 이를 막기 위해 클라이언트는 인가 요청을 보낼 때 예측 불가능한 임의 문자열인 `state`를 함께 실어 보내고, 콜백으로 돌아온 `state`가 원래 보낸 값과 일치하는지 대조한다. 일치하지 않으면 요청을 거부한다.

Spring Security는 `oauth2Login()` 구성만으로 `state` 생성과 검증을 자동으로 처리한다. 별도 코드를 작성할 필요가 없다.

## 8. 그랜트 타입 비교

| 그랜트 타입 | 용도 |
| --- | --- |
| `authorization_code` | 사용자를 대신해 로그인하는 표준 흐름. 이 실습에서 쓰는 방식이며 권장된다 |
| `client_credentials` | 사용자 없이 서버와 서버가 서로를 인증할 때 사용 |
| `refresh_token` | 만료된 `access_token`을 다시 발급받을 때 사용 |
| `implicit` | 브라우저에 토큰을 직접 노출하던 구식 방식. OAuth 2.1 초안에서 제외됐다 |
| `password` | 사용자 비밀번호를 클라이언트가 직접 받던 방식. OAuth 2.1 초안에서 제외됐다 |

2026년 8월 기준 OAuth 2.1은 아직 RFC로 확정되지 않고 IETF Internet-Draft 단계에 있다. `implicit`, `password` 그랜트를 제외하는 방향으로 논의가 이어지고 있으며, 이 실습이 처음부터 `authorization_code`만 쓰는 이유이기도 하다.

## 9. OIDC와의 관계

> OIDC(OpenID Connect)는 OAuth 2.0 위에 "이 사용자가 누구인지 인증한다"는 신원 확인 계층을 얹은 표준이다. `access_token` 외에 사용자 신원 정보를 담은 `id_token`(JWT)을 추가로 발급한다.

이번 실습은 OIDC가 아니라 `access_token`으로 제공자의 프로필 API를 직접 호출하는 **순수 OAuth2 흐름**을 쓴다. `id_token`을 검증하는 절차는 다루지 않는다. STEP 11에서 구글 `scope`에 `openid`를 넣지 않는 이유도 여기에 있다.

## 10. 최소 권한 원칙

우리 서비스가 필요한 정보는 이메일과 닉네임뿐이다. 그 이상의 권한(연락처, 캘린더, 파일 접근 등)은 요청하지 않는다. 동의 화면에 나열되는 권한 목록이 길어질수록 사용자가 동의를 포기할 가능성이 커지고, 만약 토큰이 유출되더라도 그 토큰으로 할 수 있는 일이 요청한 scope만큼만으로 제한된다. 필요한 만큼만 요청하는 것이 사용자와 서비스 양쪽 모두에게 이득이다.

## 11. 의존성 확인

`build.gradle`에 아래 한 줄이 이미 선언돼 있는지 확인한다. 새로 추가하지 않는다.

```groovy
implementation 'org.springframework.boot:spring-boot-starter-security-oauth2-client'
```

이 스타터는 `oauth2Login()` DSL, `OAuth2AuthorizedClientService`, `ClientRegistrationRepository` 등 클라이언트 쪽 OAuth2 구현을 제공한다.

## 12. 프레임워크가 기본 제공하는 경로

`spring-boot-starter-security-oauth2-client`가 클래스패스에 있으면 아래 두 경로가 별도 컨트롤러 없이 자동으로 동작한다.

| 경로 | 역할 |
| --- | --- |
| `/oauth2/authorization/{registrationId}` | 인가 요청을 시작하는 진입점. 이 경로로 이동하면 해당 제공자의 로그인 화면으로 리다이렉트된다 |
| `/login/oauth2/code/{registrationId}` | 인가 서버가 `code`를 실어 되돌아오는 콜백 수신점 |

`{registrationId}`는 `application.yaml`의 `spring.security.oauth2.client.registration` 아래 선언한 키 이름과 정확히 같아야 한다(예: `google`, `kakao`). 각 제공자 콘솔에는 `{baseUrl}/login/oauth2/code/{registrationId}` 형태의 전체 URL을 리디렉션 URI로 그대로 등록해야 한다.

## 13. `SecurityConfig`에 `formLogin`과 `oauth2Login` 함께 두기

두 로그인 방식은 같은 로그인 화면을 공유하고, 성공 후 이동 경로도 같은 정책을 따른다.

```java
http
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
    );
```

`defaultSuccessUrl("/boards", true)`의 두 번째 인자 `true`는 로그인 전에 있던 페이지가 무엇이었든 항상 `/boards`로 보낸다는 의미다. `userInfoEndpoint`에 등록하는 `customOAuth2UserService`는 STEP 11에서 작성한다.

## 14. 로그인 화면이 하나로 수렴하는 이유

폼 로그인이 성공하면 `UsernamePasswordAuthenticationToken`이, 소셜 로그인이 성공하면 `OAuth2AuthenticationToken`이 만들어진다. 두 타입은 서로 다르지만 둘 다 `Authentication` 인터페이스의 구현체다. 그래서 `@AuthenticationPrincipal`로 principal을 꺼내는 코드나 `authorizeHttpRequests`의 경로별 인가 규칙은 로그인 방식이 무엇이었는지 구분하지 않고 동일하게 동작한다. `loginPage("/login")`을 두 설정에 똑같이 지정해두면, 로그인 화면 하나에 폼과 소셜 버튼을 함께 둘 수 있다.

## 15. `registration`과 `provider`의 역할 분리

`spring.security.oauth2.client` 아래에는 두 개의 블록이 있다.

- **`registration.<id>`**: "우리 애플리케이션이 이 제공자에 어떻게 등록돼 있는가"를 담는다. `client-id`, `client-secret`, `scope` 등 클라이언트 자격 증명 정보다.
- **`provider.<id>`**: "이 제공자의 인가 서버가 어디 있는가"를 담는다. 인가 엔드포인트, 토큰 엔드포인트, 사용자 정보 엔드포인트 URL이다.

구글, 깃허브처럼 Spring Security가 미리 알고 있는 **내장(built-in) 제공자**는 `provider` 블록을 아예 쓰지 않아도 된다. 프레임워크가 해당 제공자의 엔드포인트 URL을 이미 알고 있기 때문이다.

## 16. `registration` 주요 속성

| 속성 | 설명 |
| --- | --- |
| `client-id` | 제공자 콘솔에서 발급받은 클라이언트 식별자 |
| `client-secret` | 제공자 콘솔에서 발급받은 클라이언트 비밀값 |
| `scope` | 요청할 권한 범위 목록 |
| `redirect-uri` | 콜백을 받을 URI. 보통 `{baseUrl}/login/oauth2/code/{registrationId}` 템플릿을 그대로 쓴다 |
| `client-authentication-method` | 토큰 교환 시 클라이언트를 인증하는 방식(`client_secret_basic`, `client_secret_post` 등) |
| `provider` | 이 registration이 어떤 `provider` 블록의 엔드포인트를 쓸지 지정. 내장 제공자면 생략 가능 |

## 17. 내장 제공자와 직접 명시해야 하는 제공자

Spring Security는 구글, 깃허브, 페이스북, X(트위터), 옥타(Okta)의 엔드포인트를 기본 내장하고 있어 `registration` 블록만 채우면 된다. 반면 **카카오, 네이버처럼 내장돼 있지 않은 제공자**는 `provider` 블록에 아래 네 속성을 직접 명시해야 한다.

- `authorization-uri`
- `token-uri`
- `user-info-uri`
- `user-name-attribute`

이 네 속성을 채우는 실제 값은 STEP 11에서 카카오를 연동하며 구체적으로 다룬다.

## 18. `client-secret` 외부화

`client-secret`은 절대 `application.yaml`에 값 그대로 적지 않는다. yaml에는 플레이스홀더만 남긴다.

```yaml
client-secret: ${GOOGLE_CLIENT_SECRET}
```

실제 값은 아래 중 하나로 분리해서 관리한다.

- 로컬 개발: 셸 환경 변수 또는 IDE 실행 구성의 환경 변수
- 저장소에 커밋되지 않는 `application-local.yaml` (`.gitignore`에 등록)
- 배포 환경: 클라우드 provider의 시크릿 매니저

만약 `client-secret`이 실수로 커밋됐다면, 파일을 지우고 다시 커밋하는 것만으로는 충분하지 않다. git 이력에는 과거 커밋이 그대로 남아 있어서 저장소 접근 권한이 있는 누구나 이력을 뒤져 값을 꺼낼 수 있다. **유일하게 올바른 조치는 해당 제공자 콘솔에서 시크릿을 즉시 재발급(회전)해 기존 값을 무효화하는 것**이다.

## 19. `UserDetails`와 `OAuth2User` 비교

| 구분 | `UserDetails` | `OAuth2User` |
| --- | --- | --- |
| 출처 | `CustomUserDetailsService`가 DB 조회 결과로 직접 생성 | `DefaultOAuth2UserService`가 제공자의 사용자 정보 API 응답으로 생성 |
| 식별자 표현 | `getUsername()` | `getName()` |
| 속성 접근 | 필드로 미리 정의된 값(`getNickname()` 등)만 | `getAttributes()`로 제공자가 내려준 원본 응답 전체(`Map<String, Object>`)에 접근 |

## 20. principal 타입 이원화 문제

폼 로그인 사용자의 principal은 `CustomUserDetails`이고, 소셜 로그인 사용자의 principal은 `OAuth2User`다. 두 타입은 상속 관계가 없다. 그래서 지금까지 써온 `@AuthenticationPrincipal CustomUserDetails user` 파라미터에 소셜 로그인 사용자가 접근하면, STEP 06에서 다룬 것과 같은 원리로 캐스팅이 실패해 `null`이 주입된다. 소셜 로그인 사용자가 게시글을 쓰거나 내 정보를 조회하려 하면 `NullPointerException`이 터질 수 있다는 뜻이다.

이 문제는 STEP 11에서 `CustomOAuth2User`가 `CustomUserDetails`를 **상속**하도록 만들어 해결한다. 그러면 소셜 로그인의 principal도 `CustomUserDetails` 타입으로 캐스팅에 성공하고, 기존 컨트롤러 코드를 전혀 고치지 않아도 된다.

## 동작 확인

이 STEP은 개념과 설정 구조를 이해하는 단계이므로, 실제 소셜 로그인 버튼이나 콘솔 등록은 아직 없다. 지금까지 만든 코드에 문법 오류가 없는지 확인하는 정도로 충분하다.

1. 애플리케이션을 실행해 정상적으로 기동되는지 확인한다.
2. 로그아웃 상태에서 `http://localhost:8080/login`에 접속해 기존 폼 로그인 화면이 그대로 동작하는지 확인한다.
3. 실제 구글·카카오 연동과 로그인 동작 확인은 STEP 11에서 진행한다.

## 정리

- 비밀번호를 통째로 넘기는 방식은 전체 권한 유출, 권한 범위 제한 불가, 개별 연동 해지 불가라는 세 가지 문제를 안고 있다. OAuth2는 필요한 scope만 담긴 토큰으로 이 문제를 해결한다.
- 인가 코드 그랜트는 브라우저에 토큰이 아니라 일회성 `code`만 노출시키고, 실제 토큰 교환은 서버 간 백채널에서 이뤄진다.
- `state`는 로그인 CSRF를, `client_secret`/PKCE는 각각 다른 각도에서 `code` 탈취 이후의 위험을 막는다.
- `registration`은 우리 클라이언트 정보를, `provider`는 인가 서버 엔드포인트를 담당하며, 내장 제공자는 `provider`가 필요 없다.
- 폼 로그인과 소셜 로그인 모두 `Authentication` 구현체를 만들어내지만 principal 타입이 달라서(`CustomUserDetails` vs `OAuth2User`), STEP 11에서 상속으로 통합해야 한다.

## 다음 단계
- [STEP 11. Google·Kakao 소셜 로그인 연동](./11-oauth2-google-kakao.md)
