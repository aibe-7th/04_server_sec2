# STEP 09. 작성자 권한 검증과 예외 처리

## 목표
- "로그인했다"와 "이 글의 작성자다"가 서로 다른 조건이라는 점을 이해한다.
- URL 패턴 기반 인가(필터 체인)와 데이터 기반 인가(서비스)가 왜 서로 다른 계층에서 처리되는지 이해한다.
- `BoardService`에 수정·삭제와 작성자 검증 로직을 추가한다.
- 403(권한 없음)과 404(자원 없음)를 구분해서 처리하고, `AccessDeniedException`을 가로채면 안 되는 이유를 이해한다.
- 삭제를 GET이 아닌 POST 폼으로 구현해야 하는 이유를 이해한다.

## 사전 조건
- STEP 08에서 `Board`, `BoardRepository`, `BoardService`, `BoardController`, 게시판 목록·작성·상세 화면이 완성돼 있다.
- STEP 07에서 `SecurityConfig`의 `exceptionHandling`이 `templates/error/403.html`로 연결돼 있다.

## 이번 단계에서 만드는 파일
| 경로 | 설명 |
| --- | --- |
| `src/main/java/org/example/secadv/common/GlobalExceptionHandler.java` | `NoSuchElementException` → 404 매핑 |
| `src/main/resources/templates/error/404.html` | 404 에러 화면 |

이번 STEP은 새 파일보다 기존 파일 수정이 중심이다. 아래 표는 이번 STEP에서 내용이 바뀌는 기존 파일이다.

| 경로 | 변경 내용 |
| --- | --- |
| `src/main/java/org/example/secadv/board/BoardService.java` | `update`, `delete` 메서드 추가 |
| `src/main/java/org/example/secadv/board/BoardController.java` | 수정·삭제 엔드포인트 추가 |
| `src/main/resources/templates/boards/detail.html` | `canEdit`에 따른 수정·삭제 버튼 추가 |

## 1. 인증만으로는 인가를 끝낼 수 없는 이유

"로그인했다(인증됨)"와 "이 글을 쓴 본인이다(인가됨)"는 전혀 다른 조건이다. STEP 07의 `SecurityConfig`는 `/boards/{id}/edit` 같은 URL 패턴에 `authenticated`를 걸 수는 있지만, "그 회원이 그 글의 작성자인지"는 URL만 봐서는 알 수 없다. 이 판단은 요청이 가리키는 게시글을 DB에서 실제로 읽어 작성자 id와 로그인한 사용자 id를 비교해야만 나온다.

즉 필터 체인은 요청이 들어오는 시점에 URL 패턴만으로 판단하는 정적인 규칙이고, 작성자 검증은 데이터를 조회해야 알 수 있는 동적인 규칙이다. 데이터에 종속된 규칙은 필터 체인이 처리할 수 없고, 반드시 도메인 로직(서비스) 안에서 처리해야 한다.

## 2. 인가 판단이 나뉘는 두 지점

```mermaid
flowchart LR
    A[요청] --> B["필터 체인 (SecurityConfig, URL 인가)"]
    B --> C[컨트롤러]
    C --> D["서비스 (작성자 권한 검증)"]
    D --> E[수정 · 삭제 수행]
```

필터 체인은 "로그인한 사람만 이 URL에 들어올 수 있다"는 1차 관문이고, 서비스는 "그 사람이 이 자원의 주인이 맞는가"를 확인하는 2차 관문이다. 두 관문 모두 통과해야 실제 수정·삭제가 일어난다.

## 3. BoardService.update / delete

```java
package org.example.secadv.board;

import java.util.NoSuchElementException;
import lombok.RequiredArgsConstructor;
import org.example.secadv.board.dto.BoardResponse;
import org.example.secadv.user.UserAccountRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class BoardService {

    private final BoardRepository boardRepository;
    private final UserAccountRepository userAccountRepository;

    // findAll, findById, create는 STEP 08과 동일

    @Transactional
    public void update(Long boardId, Long userAccountId, String title, String content) {
        Board board = boardRepository.findById(boardId)
                .orElseThrow(() -> new NoSuchElementException("게시글이 존재하지 않습니다: " + boardId));

        if (!board.isAuthor(userAccountId)) {
            throw new AccessDeniedException("작성자만 수정 가능");
        }

        board.update(title, content);
        // 트랜잭션 안에서 필드를 바꾸면 Dirty Checking으로 커밋 시점에 자동 UPDATE되므로 save() 호출이 필요 없다.
    }

    @Transactional
    public void delete(Long boardId, Long userAccountId) {
        Board board = boardRepository.findById(boardId)
                .orElseThrow(() -> new NoSuchElementException("게시글이 존재하지 않습니다: " + boardId));

        if (!board.isAuthor(userAccountId)) {
            throw new AccessDeniedException("작성자만 삭제 가능");
        }

        boardRepository.delete(board);
    }
}
```

두 메서드 모두 같은 3단계 패턴을 따른다. 조회 → 없으면 `NoSuchElementException` → 작성자가 아니면 `AccessDeniedException`. 이 검증이 컨트롤러가 아니라 서비스의 `@Transactional` 메서드 안에 있어야 하는 이유는, 조회·검사·변경이 하나의 트랜잭션 경계 안에서 원자적으로 일어나야 하기 때문이다. 만약 컨트롤러에서 검사만 하고 서비스에서 변경만 한다면, 그 사이에 데이터가 바뀔 여지가 생기고 검증이 무의미해질 수 있다. 또한 이 프로젝트에 컨트롤러가 여러 개(관리자용, API용 등)로 늘어나도 작성자 검증 규칙은 서비스 한 곳에만 있으면 되므로, 규칙이 여러 곳에 흩어져 어긋날 위험이 없다.

`update`에서도 setter 대신 `board.update(...)`를 호출하는 이유는 STEP 08과 같다. "무엇을 바꾸는지"가 메서드 이름에 드러나야 추적이 쉽다. `isAuthor(...)`를 `Board` 엔티티 안에 둔 이유는, 작성자 정보(`author`)를 갖고 있는 객체가 스스로 "내 작성자가 이 사람인가"를 판단하는 쪽이, 서비스가 `board.getAuthor().getId().equals(userAccountId)`처럼 엔티티 내부 구조를 직접 헤집는 것보다 응집도가 높기 때문이다.

## 4. BoardController 수정·삭제 엔드포인트

```java
package org.example.secadv.board;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.secadv.board.dto.BoardForm;
import org.example.secadv.user.CustomUserDetails;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

@Controller
@RequestMapping("/boards")
@RequiredArgsConstructor
public class BoardController {

    private final BoardService boardService;

    // list, newForm, create, detail은 STEP 08과 동일 (detail은 아래에서 canEdit 계산이 추가된다)

    @GetMapping("/{id}")
    public String detail(
            @PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails user,
            Model model
    ) {
        var board = boardService.findById(id);
        model.addAttribute("board", board);
        model.addAttribute("isLoggedIn", user != null);
        model.addAttribute("canEdit", user != null && board.authorId().equals(user.getId()));
        return "boards/detail";
    }

    @GetMapping("/{id}/edit")
    public String editForm(
            @PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails user,
            Model model
    ) {
        var board = boardService.findById(id);
        var form = new BoardForm();
        form.setTitle(board.title());
        form.setContent(board.content());
        model.addAttribute("boardForm", form);
        model.addAttribute("boardId", id);
        return "boards/form";
    }

    @PostMapping("/{id}/edit")
    public String edit(
            @PathVariable Long id,
            @Valid @ModelAttribute("boardForm") BoardForm form,
            BindingResult bindingResult,
            @AuthenticationPrincipal CustomUserDetails user,
            Model model
    ) {
        if (bindingResult.hasErrors()) {
            model.addAttribute("boardId", id);
            return "boards/form";
        }
        boardService.update(id, user.getId(), form.getTitle(), form.getContent());
        return "redirect:/boards/" + id;
    }

    @PostMapping("/{id}/delete")
    public String delete(
            @PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails user
    ) {
        boardService.delete(id, user.getId());
        return "redirect:/boards";
    }
}
```

> 비교 기준은 반드시 `authorId`다. 닉네임은 중복될 수 있고 회원이 언제든 바꿀 수 있으므로 사람을 식별하는 기준이 될 수 없다. 닉네임으로 비교하면 같은 닉네임을 쓰는 다른 회원에게 수정 버튼이 노출된다. `BoardResponse`에 `authorId`를 담아 둔 이유가 여기에 있다(STEP 08).

`canEdit`을 컨트롤러가 계산해서 모델에 담아 넘기는 이유가 있다. 익명 사용자의 경우 스프링 시큐리티가 `Authentication`의 `principal`을 `"anonymousUser"`라는 문자열로 채운다. 만약 템플릿에서 `#authentication.principal.id`처럼 직접 접근하면, 익명 사용자에게는 `principal`이 `CustomUserDetails`가 아니라 문자열이라서 `id` 프로퍼티 자체가 없어 오류가 난다. 컨트롤러는 `user == null`인 경우까지 미리 감안해서 `canEdit`을 boolean 하나로 계산해 두므로, 템플릿은 그 값만 보고 분기하면 된다.

단, 이 `canEdit`은 어디까지나 버튼을 보여줄지 말지를 정하는 UX용 분기다. 실제 차단은 여전히 `BoardService.update`/`delete`의 `isAuthor` 검증이 담당한다. 화면에서 버튼을 숨겨도 URL을 직접 조작해 요청을 보내면 서비스 단에서 다시 막힌다.

## 5. 상세 화면에 수정·삭제 버튼 추가

```html
<!DOCTYPE html>
<html xmlns:th="http://www.thymeleaf.org"
      th:replace="~{fragments/layout :: layout(~{::title}, ~{::section})}">
<head>
    <title th:text="${board.title}">게시글</title>
</head>
<body>
<section>
    <div class="stack">
        <h2 th:text="${board.title}"></h2>
        <div class="row">
            <span th:text="${board.authorNickname}"></span>
            <span th:text="${board.createdAt}"></span>
        </div>
        <p th:text="${board.content}"></p>
        <div class="actions" th:if="${canEdit}">
            <a th:href="@{/boards/{id}/edit(id=${board.id})}">수정</a>
            <form th:action="@{/boards/{id}/delete(id=${board.id})}" method="post">
                <button type="submit">삭제</button>
            </form>
        </div>
        <div class="actions">
            <a th:href="@{/boards}">목록으로</a>
        </div>
    </div>
</section>
</body>
</html>
```

## 6. 삭제는 반드시 POST 폼으로

삭제 버튼을 `<a href="/boards/1/delete">`처럼 링크로 만들면 안 된다. Thymeleaf의 `th:action` + `method="post"` 폼에는 스프링 시큐리티가 CSRF 토큰을 hidden 필드로 자동으로 실어 준다. 반면 `<a href>` 링크는 GET 요청이라 CSRF 토큰이 실리지 않고, POST 엔드포인트에 GET으로 접근하는 것 자체가 애초에 매핑되지 않아 요청이 성립하지 않는다. 억지로 GET에 삭제 로직을 매핑하면 CSRF 방어도 약해지고, "GET은 서버 상태를 바꾸지 않는 부수효과 없는 요청이어야 한다"는 HTTP 규약도 위반하게 된다. 그래서 삭제는 항상 POST 폼으로 구현한다.

## 7. 403 vs 404

| 상황 | 응답 |
| --- | --- |
| 로그인은 했지만 이 글의 작성자가 아님 | 403 |
| 요청한 id의 게시글 자체가 존재하지 않음 | 404 |
| 존재 자체를 숨겨야 하는 자원(권한 없는 사람에게 존재 여부도 알려주면 안 되는 경우) | 404로 통일 |

이 실습의 게시판은 "글이 있다는 것"까지는 누구나 알아도 되는 공개 자원이라 403/404를 그대로 구분해서 쓴다. 다만 더 민감한 자원(예: 다른 회원의 비공개 데이터)이라면, 권한이 없는 사람에게는 "존재하지만 권한이 없다"는 사실 자체를 숨기기 위해 403 대신 404를 내려주는 설계도 흔하다.

`BoardService`에서 던진 `AccessDeniedException`은 스프링 시큐리티의 `ExceptionTranslationFilter`가 필터 체인 상에서 붙잡아 STEP 07에서 설정한 `AccessDeniedHandler`로 넘기고, 그 핸들러가 `templates/error/403.html`을 보여준다. 이 흐름이 끊기지 않아야 403 처리가 정상 동작한다.

## 8. GlobalExceptionHandler — NoSuchElementException만 잡는다

```java
package org.example.secadv.common;

import java.util.NoSuchElementException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.servlet.ModelAndView;

@ControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(NoSuchElementException.class)
    public ModelAndView handleNotFound(NoSuchElementException e) {
        ModelAndView mav = new ModelAndView("error/404");
        mav.setStatus(org.springframework.http.HttpStatus.NOT_FOUND);
        return mav;
    }
}
```

```html
<!DOCTYPE html>
<html xmlns:th="http://www.thymeleaf.org"
      th:replace="~{fragments/layout :: layout(~{::title}, ~{::section})}">
<head>
    <title>페이지를 찾을 수 없습니다</title>
</head>
<body>
<section>
    <div class="stack">
        <h2>404 - 페이지를 찾을 수 없습니다</h2>
        <p>요청하신 자원이 존재하지 않습니다.</p>
        <a th:href="@{/boards}">목록으로</a>
    </div>
</section>
</body>
</html>
```

**주의: `AccessDeniedException`은 여기서 절대 가로채면 안 된다.** `@ControllerAdvice`의 `@ExceptionHandler`에 `AccessDeniedException.class`를 추가하고 싶은 유혹이 들 수 있지만, `@ControllerAdvice`는 스프링 MVC(디스패처 서블릿) 레벨에서 예외를 가로챈다. 이 레벨에서 `AccessDeniedException`을 잡아버리면, 이 예외는 스프링 시큐리티의 `ExceptionTranslationFilter`(필터 체인, MVC보다 앞단)까지 도달하지 못한다. 그 결과 STEP 07에서 공들여 설정한 `AccessDeniedHandler` → `error/403.html` 연결이 통째로 무력화되고, 대신 `GlobalExceptionHandler`가 엉뚱한 화면(또는 500)을 돌려주게 된다. `NoSuchElementException`처럼 시큐리티와 무관한 예외만 `@ControllerAdvice`에서 처리하고, `AccessDeniedException`은 시큐리티 필터 체인이 전담하도록 그대로 둔다.

## 9. 인가 책임 분담 정리

| 책임 | 구현 위치 | 왜 필요한가 |
| --- | --- | --- |
| 로그인 회원 주입 | `@AuthenticationPrincipal CustomUserDetails` (컨트롤러) | 현재 요청을 보낸 사람이 누구인지 안전하게 꺼내 쓰기 위해 |
| 필터 체인 인가 | `SecurityConfig`(STEP 07) | URL 패턴만으로 판단 가능한 "로그인 여부", "권한(Role)" 같은 정적 규칙을 요청 초입에서 걸러내기 위해 |
| 작성자 권한 검증 | `BoardService`의 `isAuthor` 사용 (STEP 09) | DB 조회 없이는 알 수 없는 "이 자원의 소유자가 맞는가"라는 동적 규칙을, 조회·검사·변경이 한 트랜잭션 안에서 원자적으로 강제되도록 하기 위해 |
| 화면 분기 | `canEdit`(컨트롤러가 계산), `sec:authorize`(템플릿) | 실제 차단이 아니라 사용자 경험을 위해 불필요한 버튼을 숨기기 위해. 실제 차단은 항상 서비스가 담당 |

## 동작 확인
- A 계정으로 로그인해 글을 하나 작성한다.
- 로그아웃 후 B 계정으로 로그인해 A가 쓴 글의 상세 페이지를 연다. 수정·삭제 버튼이 보이지 않는지 확인한다.
- B 계정으로 로그인한 상태에서 브라우저 개발자 도구나 별도 도구로 `POST /boards/{A가 쓴 글 id}/edit`을 직접 요청해 본다. `error/403.html`이 뜨는지 확인한다.
- 존재하지 않는 id로 `GET /boards/9999`에 접속해 `error/404.html`이 뜨는지 확인한다.
- 다시 A 계정으로 로그인해 본인 글의 상세 페이지를 열면 수정·삭제 버튼이 보이고, 실제로 수정·삭제가 정상 동작하는지 확인한다.

## 정리
- "로그인했다"와 "작성자 본인이다"는 다른 조건이며, 후자는 DB 조회 없이는 판단할 수 없다.
- 데이터에 종속된 인가 규칙은 필터 체인이 아니라 서비스 트랜잭션 안에서 강제한다.
- `canEdit` 같은 화면 분기는 UX일 뿐, 실제 차단은 항상 서비스의 `isAuthor` 검증이 담당한다.
- `AccessDeniedException`은 `@ControllerAdvice`가 가로채면 안 되고, 스프링 시큐리티의 `ExceptionTranslationFilter`가 처리하도록 그대로 둬야 403 흐름이 유지된다.

## 다음 단계
- [STEP 10. OAuth2 원리와 클라이언트 구성](./10-oauth2-basics.md)
