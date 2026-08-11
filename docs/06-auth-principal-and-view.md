# STEP 06. 로그인 회원 정보 활용과 화면 분기

## 목표
- 컨트롤러에서 로그인한 회원의 정보를 꺼내는 여러 방법을 비교하고, `@AuthenticationPrincipal`을 기본으로 쓰는 이유를 이해한다.
- `permitAll` 경로에서 비로그인 사용자의 principal이 `null`로 주입되는 이유를 이해하고 방어 코드를 작성한다.
- Thymeleaf에서 로그인 상태에 따라 화면을 다르게 그리는 `sec:authorize`, `sec:authentication`을 사용한다.
- 내비게이션과 CSS를 공통 프래그먼트로 뽑아 여러 템플릿에서 재사용한다.
- "화면에서 숨기는 것"과 "서버가 막는 것"이 다른 층의 문제라는 것을 구분한다.

## 사전 조건
- STEP 02~05를 통해 `UserAccount`, `Role`, `CustomUserDetails`, `CustomUserDetailsService`, 회원 가입/조회/수정/탈퇴 기능, `signup.html` / `login.html` / `user-accounts/me.html` 템플릿이 완성돼 있다.
- STEP 03에서 `config.SecurityConfig`에 `PasswordEncoder` 빈만 등록해뒀다. `SecurityFilterChain`은 아직 없고, 경로 인가 규칙은 STEP 07에서 확정한다.
- `build.gradle`에는 `org.thymeleaf.extras:thymeleaf-extras-springsecurity6` 의존성이 이미 포함돼 있다. 이번 STEP에서 새로 추가할 의존성은 없다.
- STEP 08~09에서 게시판(`board.Board`, `/boards` 경로)을 만든다. 아직 게시판 코드는 없지만, 내비게이션에 들어갈 `/boards` 링크와 경로 규칙은 이번 STEP에서 미리 선언해둔다.

## 이번 단계에서 만드는 파일

| 경로 | 설명 |
| --- | --- |
| `src/main/resources/templates/fragments/layout.html` | 공통 head(css), 로그인 상태별 내비게이션 프래그먼트 |
| `src/main/resources/static/css/app.css` | 실습 전체에서 재사용하는 최소한의 flex 기반 CSS |

이 외에 기존 `signup.html`, `login.html`, `user-accounts/me.html`에 layout 프래그먼트와 css 클래스를 적용한다(파일은 이미 STEP 05에서 만들어져 있으므로 내용만 보강한다).

## 1. 인증 정보가 컨트롤러까지 도달하는 경로

폼 로그인이 성공하면 Spring Security는 인증 결과를 `Authentication` 객체로 만들고, 이를 `SecurityContext`에 담아 `SecurityContextHolder`(기본은 `ThreadLocal`)에 보관한다. 이후 같은 요청을 처리하는 동안에는 어디서든 이 값을 꺼낼 수 있고, MVC는 컨트롤러 파라미터에 자동으로 꽂아주기도 한다.

```mermaid
flowchart LR
    A[로그인 성공] --> B[Authentication 생성]
    B --> C[SecurityContext에 보관]
    C --> D[SecurityContextHolder / ThreadLocal]
    D --> E[컨트롤러 파라미터]
```

## 2. 인증 정보를 받는 네 가지 방법

| 방법 | 특징 |
| --- | --- |
| `SecurityContextHolder.getContext().getAuthentication()` | 컨트롤러가 아닌 서비스, 유틸 등 어디서든 호출 가능. `getPrincipal()`을 다시 캐스팅해야 한다. |
| `Authentication` 파라미터 | 컨트롤러 메서드 파라미터에 선언하면 MVC가 자동으로 넣어준다. `getPrincipal()` 캐스팅은 여전히 필요하다. |
| `Principal` 파라미터 | 서블릿 표준 인터페이스. Security 없이도 쓰이는 범용 타입이라 이름 정도만 꺼낼 수 있고, 세부 정보를 쓰려면 결국 캐스팅해야 한다. |
| `@AuthenticationPrincipal CustomUserDetails` | 캐스팅 없이 바로 우리가 만든 타입으로 받는다. 이번 실습에서는 이 방법을 기본으로 쓴다. |

## 3. `@AuthenticationPrincipal`이 대신 해주는 일

내부에서는 `AuthenticationPrincipalArgumentResolver`가 `SecurityContextHolder.getContext().getAuthentication().getPrincipal()`을 호출한 뒤, 파라미터에 선언한 타입으로 캐스팅해서 넘겨준다. 즉 위에서 본 첫 번째 방법을 프레임워크가 대신 해주는 것뿐이다.

`CustomUserDetails`는 STEP 04에서 이미 `getId()`, `getUuid()`, `getNickname()`을 제공하도록 만들어뒀기 때문에, 컨트롤러에서 다시 DB를 조회하지 않고도 로그인한 회원의 식별자와 닉네임을 바로 쓸 수 있다.

```java
package org.example.secadv.user;

import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class ExampleController {

    @GetMapping("/example/me")
    public String me(@AuthenticationPrincipal CustomUserDetails userDetails) {
        return "id=" + userDetails.getId() + ", nickname=" + userDetails.getNickname();
    }
}
```

`expression`을 쓰면 객체 전체가 아니라 필드 하나만 뽑아낼 수도 있다.

```java
@GetMapping("/example/my-id")
public Long myId(@AuthenticationPrincipal(expression = "id") Long userAccountId) {
    return userAccountId;
}
```

## 4. `permitAll` 경로에서 principal이 `null`로 들어오는 문제

로그인하지 않은 사용자도 `permitAll` 경로에는 접근할 수 있다. 이때 Spring Security는 익명 사용자를 위해 `AnonymousAuthenticationToken`을 만들어두는데, 이 토큰의 principal은 우리가 만든 `CustomUserDetails`가 아니라 문자열 `"anonymousUser"`다.

`@AuthenticationPrincipal CustomUserDetails`처럼 타입을 지정해두면, 이 문자열은 `CustomUserDetails`로 캐스팅할 수 없다. 그런데 이때 예외가 던져지는 게 아니라 **조용히 `null`이 주입**된다. 그래서 `permitAll`이 걸린 경로(예: `/boards` 목록 조회)의 컨트롤러는 파라미터가 `null`일 수 있다는 전제로 코드를 짜야 한다.

```java
@GetMapping("/boards")
public String list(@AuthenticationPrincipal CustomUserDetails userDetails, Model model) {
    boolean loggedIn = userDetails != null;
    model.addAttribute("loggedIn", loggedIn);
    // ...
    return "boards/list";
}
```

null 검사를 빼먹으면 로그인하지 않은 사용자가 게시판 목록을 볼 때 `NullPointerException`이 터진다. `authenticated`가 걸린 경로(예: `/user-accounts/me`)는 애초에 비로그인 사용자가 도달할 수 없으므로 이런 null 검사가 필요 없다.

## 5. Thymeleaf에서 로그인 상태 다루기

`thymeleaf-extras-springsecurity6` 의존성은 `build.gradle`에 이미 들어 있다. 이 라이브러리가 제공하는 `sec` 네임스페이스를 쓰려면 html 루트 태그에 선언을 추가해야 한다.

```html
<html xmlns:th="http://www.thymeleaf.org"
      xmlns:sec="http://www.thymeleaf.org/extras/spring-security">
```

자주 쓰는 속성은 다음과 같다.

```html
<!-- 로그인하지 않은 사용자에게만 노출 -->
<a th:href="@{/login}" sec:authorize="isAnonymous()">로그인</a>

<!-- 로그인한 사용자에게만 노출 -->
<a th:href="@{/user-accounts/me}" sec:authorize="isAuthenticated()">내 정보</a>

<!-- ADMIN 역할을 가진 사용자에게만 노출 -->
<a th:href="@{/admin/user-accounts}" sec:authorize="hasRole('ADMIN')">회원 관리</a>

<!-- 로그인한 사용자의 이름(username) 출력 -->
<span sec:authentication="name"></span>
```

## 6. 공통 레이아웃 프래그먼트 작성

여러 화면에서 반복되는 `<head>`의 css 링크와 내비게이션을 `fragments/layout.html`로 뽑아둔다. 로그인 상태에 따라 로그인 링크와 내 정보/로그아웃 영역이 갈리고, 관리자에게만 회원 관리 링크가 보이게 한다.

```html
<!DOCTYPE html>
<html xmlns:th="http://www.thymeleaf.org"
      xmlns:sec="http://www.thymeleaf.org/extras/spring-security">
<head>
    <meta charset="UTF-8">
    <title>레이아웃 조각</title>
    <link rel="stylesheet" th:href="@{/css/app.css}">
</head>
<body>

<div th:fragment="head-css">
    <link rel="stylesheet" th:href="@{/css/app.css}">
</div>

<nav th:fragment="nav" class="nav">
    <div class="row">
        <a th:href="@{/}">Sec-Adv</a>
        <a th:href="@{/boards}">게시판</a>
    </div>
    <div class="row">
        <a th:href="@{/login}" sec:authorize="isAnonymous()">로그인</a>
        <a th:href="@{/signup}" sec:authorize="isAnonymous()">회원가입</a>

        <span sec:authorize="isAuthenticated()" sec:authentication="name"></span>
        <a th:href="@{/user-accounts/me}" sec:authorize="isAuthenticated()">내 정보</a>
        <a th:href="@{/admin/user-accounts}" sec:authorize="hasRole('ADMIN')">회원 관리</a>

        <form th:action="@{/logout}" method="post" sec:authorize="isAuthenticated()">
            <button type="submit">로그아웃</button>
        </form>
    </div>
</nav>

</body>
</html>
```

로그아웃은 링크가 아니라 반드시 **POST 폼**으로 만든다. Spring Security의 기본 로그아웃 처리는 POST 요청만 받고, `th:action`으로 렌더링되는 폼에는 Thymeleaf가 CSRF 토큰을 `hidden` 필드로 자동으로 넣어준다. `<a href="/logout">` 같은 GET 링크로 만들면 CSRF 보호에 막혀 로그아웃이 동작하지 않는다.

다른 화면에서는 다음과 같이 가져다 쓴다.

```html
<head>
    <meta charset="UTF-8">
    <title>게시판</title>
    <div th:replace="~{fragments/layout :: head-css}"></div>
</head>
<body>
<nav th:replace="~{fragments/layout :: nav}"></nav>
<!-- 본문 -->
</body>
```

## 7. 화면 분기는 보안이 아니다

`sec:authorize="hasRole('ADMIN')"`로 회원 관리 링크를 숨겨도, 그건 메뉴를 안 보여주는 것뿐이다. 일반 사용자가 주소창에 직접 `/admin/user-accounts`를 입력하면 요청은 그대로 서버까지 도달한다. `sec:authorize`는 사용자 경험(UX)을 정리하는 수단일 뿐이고, 실제로 접근을 막는 것은 STEP 07에서 작성할 `authorizeHttpRequests` 설정과 서비스 계층의 검증이다. 화면에서 숨기는 것과 서버가 막는 것은 서로 다른 층의 일이며, 후자가 없으면 전자는 아무 의미가 없다.

## 8. 공통 CSS 작성

`app.css`는 이번 STEP에서 한 번만 정의하고, 이후 STEP에서는 여기 정의된 클래스만 재사용한다. 꾸미기 요소(색상, 그림자, 애니메이션, grid) 없이 레이아웃을 잡는 데 필요한 최소한의 flex 속성만 쓴다.

```css
body {
    max-width: 720px;
    margin: 0 auto;
    padding: 16px;
}

.nav {
    display: flex;
    justify-content: space-between;
    align-items: center;
    gap: 12px;
}

.stack {
    display: flex;
    flex-direction: column;
    gap: 12px;
}

.row {
    display: flex;
    align-items: center;
    gap: 12px;
}

.form {
    display: flex;
    flex-direction: column;
    gap: 8px;
    max-width: 360px;
}

.actions {
    display: flex;
    gap: 8px;
}
```

## 9. 기존 템플릿에 레이아웃 적용

`signup.html`, `login.html`, `user-accounts/me.html`은 STEP 05에서 이미 만들어져 있다. 각 파일의 `<head>`와 최상단 내비게이션 자리를 다음과 같이 바꾼다.

- `<html>` 태그에 `xmlns:sec` 네임스페이스를 추가한다(이미 있다면 그대로 둔다).
- `<head>` 안에 `<div th:replace="~{fragments/layout :: head-css}"></div>`를 넣어 `app.css`를 불러온다.
- `<body>` 최상단에 `<nav th:replace="~{fragments/layout :: nav}"></nav>`를 넣는다.
- 폼 요소에는 `class="form"`, 폼을 감싸는 영역에는 `class="stack"`, 버튼을 나열하는 영역에는 `class="actions"`를 적용해 레이아웃을 정리한다.

이 작업은 기존 컨트롤러나 서비스 로직을 건드리지 않는다. 템플릿의 마크업만 정리하는 것이므로, 기능은 STEP 05에서 만든 그대로 동작한다.

## 동작 확인

1. 애플리케이션을 실행한다.
2. 로그아웃 상태에서 `http://localhost:8080/`에 접속해 내비게이션에 "로그인"/"회원가입" 링크만 보이고 "내 정보"/"로그아웃"은 보이지 않는지 확인한다.
3. STEP 05에서 가입한 일반 회원으로 로그인한 뒤, 내비게이션에 "내 정보"와 "로그아웃" 폼이 보이고 "회원 관리" 링크는 보이지 않는지 확인한다.
4. STEP 04의 `InitialDataLoader`가 시딩한 admin 계정으로 로그인한 뒤, 내비게이션에 "회원 관리" 링크까지 보이는지 확인한다.
5. 로그아웃 버튼을 눌러 정상적으로 로그아웃되고 다시 로그인 링크가 보이는 상태로 돌아오는지 확인한다.
6. 페이지 소스 보기로 로그아웃 폼이 `<form method="post">`이고 `hidden`으로 된 CSRF 토큰 입력 필드가 포함돼 있는지 확인한다.

## 정리

- `@AuthenticationPrincipal CustomUserDetails`는 `SecurityContextHolder`에서 principal을 꺼내 캐스팅해주는 것을 대신해주는 편의 기능이며, 이번 실습의 기본 방법으로 쓴다.
- `permitAll` 경로에서는 비로그인 사용자의 principal이 캐스팅 실패로 조용히 `null`이 되므로, 컨트롤러에서 반드시 null을 검사한다.
- `sec:authorize`, `sec:authentication`으로 화면을 로그인 상태에 따라 다르게 그릴 수 있지만, 이는 UX일 뿐 실제 접근 차단은 서버 쪽 설정이 담당한다.
- 공통 내비게이션과 CSS를 `fragments/layout.html`, `app.css`로 뽑아 재사용하는 구조를 갖췄다.

## 다음 단계
- [STEP 07. 경로 단위 인가(RBAC)](./07-rbac.md)
