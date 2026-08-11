# STEP 05. 회원 가입과 회원 CRUD·논리 삭제

## 목표
- 회원가입부터 검증, 중복 확인, 비밀번호 해시, 저장까지 이어지는 흐름을 만든다.
- 내 정보 조회, 닉네임/비밀번호 변경, 회원 탈퇴(논리 삭제) 기능을 만든다.
- `th:action`/`th:object`/`th:field` 패턴으로 Thymeleaf 폼과 CSRF를 연결한다.
- 물리 삭제와 논리 삭제의 차이를 이해하고, 왜 논리 삭제를 선택했는지 설명한다.

## 사전 조건
- STEP 04에서 `CustomUserDetails`, `CustomUserDetailsService`가 완성돼 있고, `application.yaml`의 임시 계정 설정이 제거돼 있다.
- `PasswordEncoder` 빈(STEP 03), `UserAccount`/`Role`/`UserAccountRepository`(STEP 02)가 완성돼 있다.

## 이번 단계에서 만드는 파일
| 경로 | 설명 |
| --- | --- |
| `src/main/java/org/example/secadv/user/dto/SignupRequest.java` | 회원가입 요청 DTO |
| `src/main/java/org/example/secadv/user/dto/UserAccountResponse.java` | 회원 조회 응답 DTO |
| `src/main/java/org/example/secadv/user/dto/NicknameUpdateRequest.java` | 닉네임 변경 요청 DTO |
| `src/main/java/org/example/secadv/user/dto/PasswordUpdateRequest.java` | 비밀번호 변경 요청 DTO |
| `src/main/java/org/example/secadv/common/DuplicateUsernameException.java` | 아이디 중복 예외 |
| `src/main/java/org/example/secadv/user/UserAccountService.java` | 회원가입/조회/수정/탈퇴 비즈니스 로직 |
| `src/main/java/org/example/secadv/user/UserAccountController.java` | 회원가입, 로그인 화면, 내 정보 컨트롤러 |
| `src/main/java/org/example/secadv/user/AdminUserAccountController.java` | 관리자용 회원 전체 조회 컨트롤러 |
| `src/main/resources/templates/signup.html` | 회원가입 화면 |
| `src/main/resources/templates/login.html` | 로그인 화면 |
| `src/main/resources/templates/user-accounts/me.html` | 내 정보 화면 |

## 1. 회원가입 처리 흐름

```mermaid
flowchart LR
    A[가입 폼 제출] --> B["@Validated 검증"]
    B --> C[중복 아이디 확인]
    C --> D["passwordEncoder.encode()"]
    D --> E[UserAccount 저장]
    E --> F["redirect:/login"]
```

## 2. DTO

```java
package org.example.secadv.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SignupRequest(
        @NotBlank @Size(min = 4, max = 20) String username,
        @NotBlank @Size(min = 8, max = 64) String password,
        @NotBlank @Size(min = 2, max = 20) String nickname
) {
}
```

```java
package org.example.secadv.user.dto;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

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
```

`UserAccountResponse`는 비밀번호를 절대 담지 않는다. 화면이나 API로 나가는 응답에는 애초에 `password` 필드 자체가 존재하지 않아야, 실수로라도 해시값이 노출될 여지가 없다.

```java
package org.example.secadv.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record NicknameUpdateRequest(
        @NotBlank @Size(min = 2, max = 20) String nickname
) {
}
```

```java
package org.example.secadv.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PasswordUpdateRequest(
        @NotBlank String currentPassword,
        @NotBlank @Size(min = 8, max = 64) String newPassword
) {
}
```

## 3. 예외

```java
package org.example.secadv.common;

public class DuplicateUsernameException extends RuntimeException {

    public DuplicateUsernameException(String username) {
        super("이미 사용 중인 아이디입니다: " + username);
    }
}
```

## 4. UserAccountService

```java
package org.example.secadv.user;

import org.example.secadv.common.DuplicateUsernameException;
import org.example.secadv.user.dto.SignupRequest;
import org.example.secadv.user.dto.UserAccountResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserAccountService {

    private final UserAccountRepository userAccountRepository;
    private final PasswordEncoder passwordEncoder;

    @Transactional
    public UserAccountResponse signup(SignupRequest request) {
        if (userAccountRepository.existsByUsername(request.username())) {
            throw new DuplicateUsernameException(request.username());
        }
        String encodedPassword = passwordEncoder.encode(request.password());
        UserAccount account = UserAccount.register(request.username(), encodedPassword, request.nickname());
        UserAccount saved = userAccountRepository.save(account);
        return UserAccountResponse.from(saved);
    }

    public UserAccountResponse getMyInfo(Long id) {
        UserAccount account = findById(id);
        return UserAccountResponse.from(account);
    }

    public List<UserAccountResponse> findAll() {
        return userAccountRepository.findAll().stream()
                .map(UserAccountResponse::from)
                .toList();
    }

    @Transactional
    public void changeNickname(Long id, String nickname) {
        UserAccount account = findById(id);
        account.changeNickname(nickname);
    }

    @Transactional
    public void changePassword(Long id, String currentPassword, String newPassword) {
        UserAccount account = findById(id);
        if (!passwordEncoder.matches(currentPassword, account.getPassword())) {
            throw new IllegalArgumentException("현재 비밀번호가 일치하지 않습니다.");
        }
        account.changePassword(passwordEncoder.encode(newPassword));
    }

    @Transactional
    public void withdraw(Long id) {
        UserAccount account = findById(id);
        account.withdraw();
    }

    private UserAccount findById(Long id) {
        return userAccountRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("존재하지 않는 회원입니다: " + id));
    }
}
```

`changeNickname`, `changePassword`, `withdraw`는 조회한 엔티티의 상태 변경 메서드만 호출한다. 트랜잭션이 끝나며 변경 감지(dirty checking)로 자동 반영되므로 별도 `save()` 호출이 필요 없다.

`changePassword`는 `passwordEncoder.matches(currentPassword, ...)`로 현재 비밀번호가 맞는지 먼저 확인한 뒤에만 새 비밀번호로 바꾼다. 로그인 세션이 유지되고 있다는 이유만으로 비밀번호 변경을 허용하면, 자리를 비운 사이 다른 사람이 비밀번호를 바꿔치기할 수 있기 때문이다.

## 5. UserAccountController

```java
package org.example.secadv.user;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

import org.example.secadv.user.dto.NicknameUpdateRequest;
import org.example.secadv.user.dto.PasswordUpdateRequest;
import org.example.secadv.user.dto.SignupRequest;
import org.example.secadv.user.dto.UserAccountResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

import lombok.RequiredArgsConstructor;

@Controller
@RequiredArgsConstructor
public class UserAccountController {

    private final UserAccountService userAccountService;

    @GetMapping("/signup")
    public String signupForm(Model model) {
        model.addAttribute("signupRequest", new SignupRequest("", "", ""));
        return "signup";
    }

    @PostMapping("/signup")
    public String signup(@Validated @ModelAttribute("signupRequest") SignupRequest request,
                          BindingResult bindingResult) {
        if (bindingResult.hasErrors()) {
            return "signup";
        }
        userAccountService.signup(request);
        return "redirect:/login?signup";
    }

    @GetMapping("/login")
    public String loginForm() {
        return "login";
    }

    // @AuthenticationPrincipal로 로그인 회원 정보를 꺼내는 방법은 STEP 06에서 자세히 다룬다.
    @GetMapping("/user-accounts/me")
    public String myInfo(@AuthenticationPrincipal CustomUserDetails principal, Model model) {
        UserAccountResponse response = userAccountService.getMyInfo(principal.getId());
        model.addAttribute("me", response);
        model.addAttribute("nicknameUpdateRequest", new NicknameUpdateRequest(""));
        model.addAttribute("passwordUpdateRequest", new PasswordUpdateRequest("", ""));
        return "user-accounts/me";
    }

    @PostMapping("/user-accounts/me/nickname")
    public String changeNickname(@AuthenticationPrincipal CustomUserDetails principal,
                                  @Validated @ModelAttribute("nicknameUpdateRequest") NicknameUpdateRequest request,
                                  BindingResult bindingResult,
                                  Model model) {
        if (bindingResult.hasErrors()) {
            model.addAttribute("me", userAccountService.getMyInfo(principal.getId()));
            model.addAttribute("passwordUpdateRequest", new PasswordUpdateRequest("", ""));
            return "user-accounts/me";
        }
        userAccountService.changeNickname(principal.getId(), request.nickname());
        return "redirect:/user-accounts/me";
    }

    @PostMapping("/user-accounts/me/password")
    public String changePassword(@AuthenticationPrincipal CustomUserDetails principal,
                                  @Validated @ModelAttribute("passwordUpdateRequest") PasswordUpdateRequest request,
                                  BindingResult bindingResult,
                                  Model model) {
        if (bindingResult.hasErrors()) {
            model.addAttribute("me", userAccountService.getMyInfo(principal.getId()));
            model.addAttribute("nicknameUpdateRequest", new NicknameUpdateRequest(""));
            return "user-accounts/me";
        }
        userAccountService.changePassword(principal.getId(), request.currentPassword(), request.newPassword());
        return "redirect:/user-accounts/me";
    }

    @PostMapping("/user-accounts/me/withdraw")
    public String withdraw(@AuthenticationPrincipal CustomUserDetails principal,
                            HttpServletRequest request,
                            HttpServletResponse response) {
        userAccountService.withdraw(principal.getId());

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        new SecurityContextLogoutHandler().logout(request, response, auth);

        return "redirect:/login?withdrawn";
    }
}
```

탈퇴 처리는 두 단계다. 먼저 `UserAccount.enabled`를 `false`로 바꾸고, 곧이어 `SecurityContextLogoutHandler`로 현재 세션을 강제 종료한다. 이 두 번째 단계가 없으면 탈퇴한 뒤에도 브라우저에 남아 있는 세션으로는 계속 로그인 상태가 유지된다.

관리자용 전체 조회는 회원 도메인 컨트롤러와 분리해 별도 클래스로 둔다.

```java
package org.example.secadv.user;

import org.example.secadv.user.dto.UserAccountResponse;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import lombok.RequiredArgsConstructor;

@Controller
@RequiredArgsConstructor
public class AdminUserAccountController {

    private final UserAccountService userAccountService;

    @GetMapping("/admin/user-accounts")
    public String list(Model model) {
        model.addAttribute("users", userAccountService.findAll());
        return "admin/user-accounts";
    }
}
```

`/admin/user-accounts`를 관리자만 접근하게 막는 인가 규칙은 STEP 07에서 붙인다. 지금 단계에서는 아직 모든 경로가 인증만 하면 열려 있다.

## 6. 템플릿

CSS 클래스(`app.css`)는 STEP 06에서 정의한다. 여기서는 구조만 잡고, `<link>` 참조만 미리 넣어둔다.

`signup.html`

```html
<!DOCTYPE html>
<html lang="ko" xmlns:th="http://www.thymeleaf.org">
<head>
    <meta charset="UTF-8">
    <title>회원가입</title>
    <link rel="stylesheet" th:href="@{/css/app.css}">
</head>
<body>
<h1>회원가입</h1>
<form th:action="@{/signup}" th:object="${signupRequest}" method="post">
    <div>
        <label for="username">아이디</label>
        <input type="text" id="username" th:field="*{username}">
        <p th:if="${#fields.hasErrors('username')}" th:errors="*{username}"></p>
    </div>
    <div>
        <label for="password">비밀번호</label>
        <input type="password" id="password" th:field="*{password}">
        <p th:if="${#fields.hasErrors('password')}" th:errors="*{password}"></p>
    </div>
    <div>
        <label for="nickname">닉네임</label>
        <input type="text" id="nickname" th:field="*{nickname}">
        <p th:if="${#fields.hasErrors('nickname')}" th:errors="*{nickname}"></p>
    </div>
    <button type="submit">가입하기</button>
</form>
</body>
</html>
```

`login.html`

```html
<!DOCTYPE html>
<html lang="ko" xmlns:th="http://www.thymeleaf.org">
<head>
    <meta charset="UTF-8">
    <title>로그인</title>
    <link rel="stylesheet" th:href="@{/css/app.css}">
</head>
<body>
<h1>로그인</h1>
<p th:if="${param.error}">아이디 또는 비밀번호가 올바르지 않습니다.</p>
<p th:if="${param.logout}">로그아웃되었습니다.</p>
<p th:if="${param.signup}">회원가입이 완료되었습니다. 로그인해주세요.</p>
<p th:if="${param.withdrawn}">회원 탈퇴가 완료되었습니다.</p>
<form th:action="@{/login}" method="post">
    <div>
        <label for="username">아이디</label>
        <input type="text" id="username" name="username">
    </div>
    <div>
        <label for="password">비밀번호</label>
        <input type="password" id="password" name="password">
    </div>
    <button type="submit">로그인</button>
</form>
<p><a th:href="@{/signup}">회원가입</a></p>
</body>
</html>
```

`login.html`은 아이디/비밀번호 필드를 `name="username"`, `name="password"`로 직접 고정한 커스텀 폼이다. `/login` 경로를 로그인 페이지로 등록하고 파라미터명을 맞추는 작업은 STEP 07에서 `SecurityFilterChain`을 구성하며 이어진다.

`user-accounts/me.html`

```html
<!DOCTYPE html>
<html lang="ko" xmlns:th="http://www.thymeleaf.org">
<head>
    <meta charset="UTF-8">
    <title>내 정보</title>
    <link rel="stylesheet" th:href="@{/css/app.css}">
</head>
<body>
<h1>내 정보</h1>
<dl>
    <dt>아이디</dt>
    <dd th:text="${me.username}"></dd>
    <dt>닉네임</dt>
    <dd th:text="${me.nickname}"></dd>
    <dt>권한</dt>
    <dd th:text="${me.roles}"></dd>
    <dt>가입일</dt>
    <dd th:text="${me.createdAt}"></dd>
</dl>

<h2>닉네임 변경</h2>
<form th:action="@{/user-accounts/me/nickname}" th:object="${nicknameUpdateRequest}" method="post">
    <input type="text" th:field="*{nickname}">
    <p th:if="${#fields.hasErrors('nickname')}" th:errors="*{nickname}"></p>
    <button type="submit">변경</button>
</form>

<h2>비밀번호 변경</h2>
<form th:action="@{/user-accounts/me/password}" th:object="${passwordUpdateRequest}" method="post">
    <input type="password" th:field="*{currentPassword}" placeholder="현재 비밀번호">
    <input type="password" th:field="*{newPassword}" placeholder="새 비밀번호">
    <p th:if="${#fields.hasErrors('currentPassword')}" th:errors="*{currentPassword}"></p>
    <p th:if="${#fields.hasErrors('newPassword')}" th:errors="*{newPassword}"></p>
    <button type="submit">변경</button>
</form>

<h2>회원 탈퇴</h2>
<form th:action="@{/user-accounts/me/withdraw}" method="post">
    <button type="submit">탈퇴하기</button>
</form>
</body>
</html>
```

## 7. th:action과 CSRF, th:object/th:field/th:errors

Spring Security는 기본적으로 CSRF 보호가 켜져 있어서, GET이 아닌 요청(POST 등)에는 유효한 CSRF 토큰이 함께 와야 한다. Thymeleaf에서 `<form th:action="@{...}">`처럼 `th:action`을 쓰면 `thymeleaf-extras-springsecurity6` 연동을 통해 CSRF 토큰이 담긴 `<input type="hidden">`이 자동으로 폼에 삽입된다. 반대로 순수 HTML `action` 속성만 쓰면 이 토큰이 빠져서 서버가 403(Forbidden)으로 요청을 거부한다.

`th:object`는 폼이 어떤 커맨드 객체를 다루는지 지정하고, `th:field="*{필드명}"`은 그 객체의 필드와 `<input>`을 양방향으로 연결해 `id`/`name`/`value`를 자동 채워준다. `th:errors="*{필드명}"`은 검증 실패 시 해당 필드에 걸린 오류 메시지를 출력한다.

검증에 실패해서 폼이 다시 렌더링될 때, 아이디나 닉네임처럼 `type="text"`인 필드는 입력했던 값이 그대로 다시 채워진다. 하지만 `type="password"` 필드는 브라우저가 보안상 이유로 항상 빈 값으로 표시하므로, 비밀번호를 다시 입력하도록 안내하는 편이 자연스럽다.

## 8. 물리 삭제 vs 논리 삭제

| 구분 | 물리 삭제 | 논리 삭제 |
| --- | --- | --- |
| 방식 | `DELETE` 쿼리로 행 자체를 제거 | 상태 플래그(`enabled = false`)만 변경 |
| 장점 | 데이터가 완전히 사라져 관리가 단순함 | 이력 보존, 연관 데이터(작성 글 등) 유지, 복구 가능 |
| 단점 | 이력·연관 데이터가 함께 사라져 복구 불가 | 조회 조건에서 `enabled` 필터를 빠뜨리면 탈퇴 계정이 노출될 위험 |

이 실습은 논리 삭제를 채택한다. `UserAccount.withdraw()`가 `enabled`를 `false`로 바꾸기만 하고 행을 지우지 않으므로, 이 회원이 작성한 게시글(STEP 08 이후)의 작성자 연관관계가 끊어지지 않는다.

다만 논리 삭제는 "탈퇴한 회원을 조회 결과에서 제대로 걸러내는지"를 항상 신경 써야 한다. Hibernate의 `@SQLDelete` + `@SQLRestriction`(구버전은 `@Where`)을 엔티티에 붙이면, `delete()` 호출을 `UPDATE ... SET enabled = false`로 바꿔치기하고 모든 조회 쿼리에 자동으로 `enabled = true` 조건을 끼워 넣어준다. 이 실습에서는 조건을 직접 다루는 흐름을 보여주기 위해 이 어노테이션 없이, `enabled` 플래그를 직접 관리하는 방식으로 진행한다.

또 하나 짚어둘 점은 `username`에 걸린 unique 제약이다. 논리 삭제라서 탈퇴한 회원의 `username` 행이 테이블에 그대로 남기 때문에, 같은 아이디로 재가입을 시도하면 `existsByUsername` 검사에 걸려 가입이 막힌다. 이 실습에서는 재가입 아이디 재사용 정책을 별도로 다루지 않고, 탈퇴한 아이디는 재사용할 수 없는 상태로 둔다.

## 동작 확인
- `/signup`에서 새 계정을 만든다. 아이디를 비우거나 너무 짧게 입력해 검증 메시지가 뜨는지 확인한다.
- 같은 아이디로 다시 가입을 시도해 실패하는지(`DuplicateUsernameException`) 확인한다.
- `/login`에서 방금 만든 계정으로 로그인한다.
- `/user-accounts/me`에서 내 정보가 보이는지 확인하고, 닉네임을 변경해본다.
- 비밀번호 변경 폼에서 현재 비밀번호를 일부러 틀리게 입력해 실패하는지 확인한다.
- `/user-accounts/me/withdraw`로 탈퇴한 뒤, 같은 계정으로 다시 로그인을 시도해 차단되는지 확인한다.
- H2 콘솔(`/h2-console`)에서 `USER_ACCOUNT` 테이블의 `enabled` 컬럼이 `FALSE`로 바뀌었는지, 행 자체는 남아 있는지 확인한다.

## 구현 시 보완한 점

문서의 코드를 그대로 옮기면 정상적인 입력 오류가 500 에러 페이지로 나타난다. 실제 구현에서는 두 곳을 보완했다.

- **중복 아이디 가입**: `UserAccountService.signup`이 던지는 `DuplicateUsernameException`을 받는 코드가 없어 500이 응답된다. 이미 쓰이는 아이디는 서버 장애가 아니라 사용자의 정상적인 입력 오류이므로, `UserAccountController.signup`에서 잡아 `bindingResult.rejectValue("username", ...)`로 폼에 되돌린다.
- **현재 비밀번호 불일치**: `changePassword`가 던지는 `IllegalArgumentException`도 마찬가지다. `currentPassword` 필드 오류로 되돌려 사용자가 다시 입력할 수 있게 한다.

두 경우 모두 폼을 다시 렌더링하므로, 컨트롤러가 뷰에 필요한 모델 속성(`userAccount`, 반대편 요청 DTO)을 다시 채워 넣어야 한다.

또 모델 속성명은 문서의 `me`·`users` 대신 타입명을 따르는 `userAccount`·`userAccounts`를 쓴다. 컨트롤러와 템플릿이 같은 이름을 봐야 하므로 한쪽만 바꾸면 화면이 깨진다.

## 정리
- 회원가입은 검증 → 중복 확인 → 해시 → 저장 순서로 처리하고, 응답 DTO에는 비밀번호를 절대 담지 않는다.
- 비밀번호 변경은 현재 비밀번호 확인을 선행해야 세션 탈취만으로 비밀번호를 바꿀 수 없다.
- `th:action`을 쓰면 CSRF 토큰이 자동으로 폼에 실린다. 순수 `action`은 403의 원인이 된다.
- 회원 탈퇴는 `enabled = false` 논리 삭제로 처리하고, 세션도 함께 종료해야 탈퇴 즉시 로그인이 막힌다.

## 다음 단계
- [STEP 06. 로그인 회원 정보 활용과 화면 분기](./06-auth-principal-and-view.md)
