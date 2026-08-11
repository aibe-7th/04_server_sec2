# STEP 08. 게시판 CRUD와 작성자 매핑

## 목표
- 작성자를 문자열이 아니라 `UserAccount` 연관관계로 매핑해야 하는 이유를 이해한다.
- `Board` 엔티티, 리포지토리, 서비스, 컨트롤러, 뷰까지 게시판 목록·작성·상세 기능을 완성한다.
- 지연 로딩과 N+1 문제, `@EntityGraph`/`join fetch`로 대응하는 방법을 이해한다.
- 엔티티를 뷰에 직접 넘기지 않고 DTO로 변환해서 넘기는 이유를 이해한다.
- 로그인 여부에 따라 화면이 달라지는 익명 접근 가능 페이지를 구현한다.

## 사전 조건
- STEP 02: `BaseTimeEntity`, `Role`, `UserAccount`, `UserAccountRepository`가 완성돼 있다.
- STEP 04: `CustomUserDetails`(`getId()`, `getNickname()` 제공), `CustomUserDetailsService`가 완성돼 있다.
- STEP 05: 회원 가입/조회/수정/탈퇴가 완성돼 있다.
- STEP 06: `@AuthenticationPrincipal` 사용법, `fragments/layout.html`, `static/css/app.css`(`.nav`, `.stack`, `.row`, `.form`, `.actions` 클래스)가 완성돼 있고, permitAll 경로에서 principal이 null이 될 수 있다는 점도 확인했다.
- STEP 07: `SecurityConfig`에 `GET /boards`, `GET /boards/{id}`는 `permitAll`, 나머지는 `authenticated`로 확정돼 있고 `templates/error/403.html` 연결도 끝나 있다.

## 이번 단계에서 만드는 파일
| 경로 | 설명 |
| --- | --- |
| `src/main/java/org/example/secadv/board/Board.java` | 게시글 엔티티 |
| `src/main/java/org/example/secadv/board/BoardRepository.java` | 게시글 리포지토리 |
| `src/main/java/org/example/secadv/board/dto/BoardForm.java` | 작성 폼 바인딩용 DTO |
| `src/main/java/org/example/secadv/board/dto/BoardResponse.java` | 뷰 전달용 응답 DTO |
| `src/main/java/org/example/secadv/board/BoardService.java` | 게시글 조회/작성 서비스 |
| `src/main/java/org/example/secadv/board/BoardController.java` | 게시글 컨트롤러 |
| `src/main/resources/templates/boards/list.html` | 목록 화면 |
| `src/main/resources/templates/boards/form.html` | 작성 폼 화면 |
| `src/main/resources/templates/boards/detail.html` | 상세 화면 |

## 1. 작성자를 문자열로 두지 않는 이유

`Board`에 `String authorName`을 그냥 두면 두 가지 문제가 생긴다. 첫째, STEP 05에서 만든 닉네임 변경 기능으로 회원이 닉네임을 바꾸면 과거에 쓴 글에는 예전 닉네임이 그대로 남아 화면 표시가 어긋난다. 둘째, 문자열만으로는 "이 글의 작성자가 지금 로그인한 이 사람인가"를 판단할 근거가 없다. 동명이인이 있으면 구분이 안 되고, 애초에 회원 식별자와 연결되지 않으니 STEP 09에서 다룰 작성자 권한 검증 자체가 불가능하다.

그래서 `Board`는 `String` 대신 `UserAccount author` 연관관계로 작성자를 매핑하고, 작성자 비교는 항상 화면에 보이는 닉네임이 아니라 `UserAccount`의 `id`를 기준으로 한다.

## 2. Board 엔티티

```java
package org.example.secadv.board;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.example.secadv.common.BaseTimeEntity;
import org.example.secadv.user.UserAccount;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Builder
public class Board extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false, length = 5000)
    private String content;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "author_id")
    private UserAccount author;

    public static Board write(String title, String content, UserAccount author) {
        return Board.builder()
                .title(title)
                .content(content)
                .author(author)
                .build();
    }

    public void update(String title, String content) {
        this.title = title;
        this.content = content;
    }

    public boolean isAuthor(Long userAccountId) {
        return this.author.getId().equals(userAccountId);
    }
}
```

세터 대신 `write`, `update`, `isAuthor` 같은 의도가 드러나는 메서드를 두는 이유는, "무엇을 바꾸는지"가 메서드 이름에 그대로 드러나야 코드를 읽는 사람이 상태 변경 지점을 쉽게 추적할 수 있기 때문이다. `setTitle(String)`을 아무 데서나 호출할 수 있게 열어 두면, 나중에 "이 필드가 어디서 왜 바뀌는지" 추적하기가 어려워진다.

## 3. 지연 로딩과 목록 화면의 N+1

`@ManyToOne(fetch = FetchType.LAZY)`로 즉시 로딩(EAGER)을 막았다. 즉시 로딩은 `Board`를 하나만 조회해도 매번 `UserAccount`까지 함께 조회해 버려서 불필요한 조인이 항상 따라붙는다.

그런데 지연 로딩도 공짜가 아니다. 목록 화면에서 게시글 100건을 조회한 뒤 각 게시글의 `author.getNickname()`을 호출하면, 지연 로딩 프록시가 그 시점에 건마다 추가 쿼리를 날린다. 게시글 목록 쿼리 1번 + 작성자 조회 100번 = 총 101번의 쿼리가 나가는 전형적인 N+1 문제다. 그래서 목록을 조회하는 시점에 작성자까지 함께 가져오도록 리포지토리 쿼리를 작성해야 한다.

## 4. BoardRepository

```java
package org.example.secadv.board;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BoardRepository extends JpaRepository<Board, Long> {

    @EntityGraph(attributePaths = "author")
    List<Board> findAllByOrderByCreatedAtDesc();

    @Query("select b from Board b join fetch b.author where b.id = :id")
    Optional<Board> findWithAuthorById(@Param("id") Long id);
}
```

`@EntityGraph`는 메서드 이름으로 만든 쿼리 결과에 "이 연관관계는 같이 가져와라"는 힌트를 얹는 방식이고, `join fetch`는 JPQL을 직접 써서 조인 방식을 명시하는 방식이다. 단순 목록 조회처럼 쿼리 자체는 이름으로 충분할 때는 `@EntityGraph`가 간결하고, 조건이 복잡하거나 조인 방식을 세밀하게 통제하고 싶을 때는 `join fetch`가 더 명확하다.

## 5. 엔티티를 뷰에 직접 넘기지 않는 이유

```java
package org.example.secadv.board.dto;

import java.time.Instant;
import org.example.secadv.board.Board;

public record BoardResponse(
        Long id,
        String title,
        String content,
        Long authorId,
        String authorNickname,
        Instant createdAt
) {
    public static BoardResponse from(Board board) {
        return new BoardResponse(
                board.getId(),
                board.getTitle(),
                board.getContent(),
                board.getAuthor().getId(),
                board.getAuthor().getNickname(),
                board.getCreatedAt()
        );
    }
}
```

`authorNickname`은 화면에 보여줄 값이고, `authorId`는 STEP 09에서 "이 글의 작성자가 지금 로그인한 사람인가"를 판정할 때 쓴다. 닉네임은 중복될 수 있고 변경도 가능하므로 사람을 식별하는 기준으로 쓰면 안 된다. 사람 비교는 언제나 id로 한다.

컨트롤러가 `Board` 엔티티를 그대로 모델에 담아 뷰에 넘기면 두 가지 문제가 생긴다. 하나는 지연 로딩 프록시가 뷰 렌더링 시점(트랜잭션 밖)에 접근되면서 `LazyInitializationException`이 터지거나, 반대로 세션이 열려 있으면 의도치 않은 추가 쿼리가 발생한다는 점이다. 다른 하나는 `UserAccount`처럼 비밀번호 해시 같은 민감 필드를 가진 연관 엔티티가 뷰 템플릿에서 그대로 접근 가능해진다는 점이다. `BoardResponse`처럼 뷰에 꼭 필요한 필드만 담은 DTO로 변환해서 넘기면 두 문제 모두 피할 수 있다.

`BoardForm`은 작성 폼 바인딩 전용이라 응답용 record와 구분해서 클래스로 둔다.

```java
package org.example.secadv.board.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class BoardForm {

    @NotBlank
    @Size(max = 100)
    private String title;

    @NotBlank
    @Size(max = 5000)
    private String content;
}
```

## 6. BoardService

```java
package org.example.secadv.board;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.example.secadv.board.dto.BoardResponse;
import org.example.secadv.user.UserAccountRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class BoardService {

    private final BoardRepository boardRepository;
    private final UserAccountRepository userAccountRepository;

    @Transactional(readOnly = true)
    public List<BoardResponse> findAll() {
        return boardRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(BoardResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public BoardResponse findById(Long id) {
        Board board = boardRepository.findWithAuthorById(id)
                .orElseThrow();
        return BoardResponse.from(board);
    }

    @Transactional
    public Long create(String title, String content, Long authorId) {
        var author = userAccountRepository.getReferenceById(authorId);
        Board board = Board.write(title, content, author);
        return boardRepository.save(board).getId();
    }
}
```

`create`에서 `userAccountRepository.getReferenceById(authorId)`를 쓰는 이유는, 실제로 `UserAccount`를 DB에서 조회하지 않고 프록시 객체만 만들어서 연관관계를 걸기 위해서다. `authorId`는 `@AuthenticationPrincipal`로 얻은, 이미 인증을 통과한 값이므로 존재 확인용 조회 쿼리를 한 번 더 날릴 필요가 없다. 이렇게 연관관계만 연결하면 되는 상황에 `getReferenceById`가 적합하고, 작성자 정보 자체를 화면에 보여줘야 하는 상황이라면 `findById`로 실제 조회가 필요하다.

## 7. BoardController

```java
package org.example.secadv.board;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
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

    @GetMapping
    public String list(@AuthenticationPrincipal CustomUserDetails user, Model model) {
        model.addAttribute("boards", boardService.findAll());
        model.addAttribute("isLoggedIn", user != null);
        return "boards/list";
    }

    @GetMapping("/new")
    public String newForm(Model model) {
        model.addAttribute("boardForm", new org.example.secadv.board.dto.BoardForm());
        return "boards/form";
    }

    @PostMapping
    public String create(
            @Valid @ModelAttribute("boardForm") org.example.secadv.board.dto.BoardForm form,
            BindingResult bindingResult,
            @AuthenticationPrincipal CustomUserDetails user,
            Model model
    ) {
        if (bindingResult.hasErrors()) {
            return "boards/form";
        }
        Long boardId = boardService.create(form.getTitle(), form.getContent(), user.getId());
        return "redirect:/boards/" + boardId;
    }

    @GetMapping("/{id}")
    public String detail(
            @PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails user,
            Model model
    ) {
        model.addAttribute("board", boardService.findById(id));
        model.addAttribute("isLoggedIn", user != null);
        return "boards/detail";
    }
}
```

`/boards/new`, `POST /boards`는 STEP 07 설정상 `authenticated`라서 여기 도달했다는 것 자체가 이미 로그인된 상태임이 보장되므로, 여기서는 `user`가 null인 경우를 따로 처리하지 않는다. 반면 목록·상세는 `permitAll`이라 익명 방문자도 들어올 수 있으므로 `user`가 null일 수 있는 경로다.

폼에 `authorId`를 hidden 필드로 두지 않는 이유는, hidden 필드는 클라이언트(브라우저 개발자 도구, 조작된 요청)가 얼마든지 바꿀 수 있는 값이기 때문이다. 폼에 `authorId=3`을 심어 두면 공격자가 이 값을 다른 사람의 id로 바꿔서 남의 이름으로 글이 등록되게 만들 수 있다. 그래서 작성자는 클라이언트가 보내는 폼 값이 아니라, 서버가 `@AuthenticationPrincipal`로 인증 컨텍스트에서 직접 확보한 값(`user.getId()`)만 사용한다.

목록·상세는 익명 방문자도 볼 수 있으므로 `user`가 `null`인 게 정상 경로다. 컨트롤러는 `isLoggedIn`을 모델에 담아 화면에 로그인 여부를 전달하고, 화면은 이 값과 `sec:authorize`로 로그인 상태에 따라 다른 요소(글쓰기 버튼 등)를 보여준다.

## 8. 목록 화면

```html
<!DOCTYPE html>
<html xmlns:th="http://www.thymeleaf.org" xmlns:sec="http://www.thymeleaf.org/extras/spring-security"
      th:replace="~{fragments/layout :: layout(~{::title}, ~{::section})}">
<head>
    <title>게시판</title>
</head>
<body>
<section>
    <div class="row">
        <h2>게시판</h2>
        <a th:if="${isLoggedIn}" th:href="@{/boards/new}">글쓰기</a>
    </div>
    <div class="stack">
        <div class="row" th:each="board : ${boards}">
            <a th:href="@{/boards/{id}(id=${board.id})}" th:text="${board.title}"></a>
            <span th:text="${board.authorNickname}"></span>
            <span th:text="${board.createdAt}"></span>
        </div>
    </div>
</section>
</body>
</html>
```

## 9. 작성 폼 화면

```html
<!DOCTYPE html>
<html xmlns:th="http://www.thymeleaf.org"
      th:replace="~{fragments/layout :: layout(~{::title}, ~{::section})}">
<head>
    <title>글쓰기</title>
</head>
<body>
<section>
    <h2>글쓰기</h2>
    <form class="form" th:action="@{/boards}" th:object="${boardForm}" method="post">
        <div class="stack">
            <input type="text" th:field="*{title}" placeholder="제목">
            <span th:if="${#fields.hasErrors('title')}" th:errors="*{title}"></span>
            <textarea th:field="*{content}" placeholder="내용"></textarea>
            <span th:if="${#fields.hasErrors('content')}" th:errors="*{content}"></span>
            <div class="actions">
                <button type="submit">등록</button>
            </div>
        </div>
    </form>
</section>
</body>
</html>
```

## 10. 상세 화면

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
        <div class="actions">
            <a th:href="@{/boards}">목록으로</a>
        </div>
    </div>
</section>
</body>
</html>
```

수정·삭제 버튼은 작성자 본인에게만 보여야 하므로 STEP 09에서 `canEdit` 모델 속성과 함께 추가한다.

## 11. 로그인 성공 후 목록으로 이동

STEP 07 `SecurityConfig`에 설정한 `defaultSuccessUrl("/boards")`와 이번 STEP의 `GET /boards`가 맞물려서, 로그인에 성공하면 곧바로 게시판 목록으로 이동한다.

## 동작 확인
- 로그아웃 상태에서 `/boards`, `/boards/{id}`에 접속해 목록·상세가 정상적으로 열리는지 확인한다. 이때 "글쓰기" 링크는 보이지 않아야 한다.
- 로그인 후 `/boards/new`에서 글을 작성하고 제출하면 방금 작성한 글의 상세 페이지로 이동하는지 확인한다.
- `/h2-console`에 접속해 `board` 테이블을 조회하고, 방금 작성한 글의 `author_id` 컬럼에 로그인한 회원의 `id`가 정확히 들어갔는지 확인한다.
- 게시글을 여러 건 등록한 뒤 목록 화면을 열어, 각 글마다 작성자 닉네임이 올바르게 표시되는지 확인한다.

## 구현 시 보완한 점

`BoardService.create`의 반환형을 `Long`(생성된 게시글 id) 대신 `void`로 구현했다. 반환값을 쓰는 곳이 없고, 컨트롤러는 생성 직후 상세 페이지가 아니라 목록(`redirect:/boards`)으로 이동한다. 생성 직후 상세 페이지로 보내고 싶다면 `create`가 저장된 엔티티의 id를 반환하도록 바꾸면 된다.

## 정리
- 작성자는 문자열이 아니라 `UserAccount` 연관관계로 매핑하고, 비교는 항상 id 기준으로 한다.
- 지연 로딩만으로는 N+1을 막지 못하므로, 목록·상세 조회 쿼리에서 `@EntityGraph`/`join fetch`로 작성자를 함께 가져온다.
- 뷰에는 엔티티가 아니라 DTO(`BoardResponse`)를 넘겨 지연 로딩 프록시 노출과 민감 필드 노출을 막는다.
- 작성자 id는 폼이 아니라 서버의 인증 컨텍스트에서만 가져와야 위조를 막을 수 있다.

## 다음 단계
- [STEP 09. 작성자 권한 검증과 예외 처리](./09-author-authorization.md)
