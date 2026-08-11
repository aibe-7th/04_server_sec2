# STEP 01. 프로젝트 초기 설정과 폼 로그인 확인

## 목표
- `application.yaml`을 작성해서 H2 인메모리 DB와 JPA, Thymeleaf, H2 콘솔을 연결한다.
- 임시 인메모리 계정으로 Spring Security 기본 로그인 폼이 동작하는 것을 확인한다.
- H2 콘솔에 접속해서 DB가 실제로 떠 있는 것을 확인한다.
- `spring.security.user.*` 자동 구성의 한계를 이해하고, 왜 DB 기반 회원 관리로 옮겨야 하는지 파악한다.
- 앞으로 코드를 채워 넣을 패키지 뼈대(`common`, `config`, `user`, `board`)를 만든다.

## 사전 조건
- STEP 00에서 실습 전체 흐름과 개발 환경을 확인했다.
- 프로젝트에는 `org.example.secadv.SecAdvApplication` 클래스 하나와, `spring.application.name: sec-adv`만 적힌 `application.yaml`이 있다.
- `build.gradle`에는 필요한 의존성이 이미 모두 들어 있다 (STEP 00 참고). 이번 STEP에서 의존성을 추가하지 않는다.

## 이번 단계에서 만드는 파일

| 경로 | 설명 |
| --- | --- |
| `src/main/resources/application.yaml` | H2, JPA, Thymeleaf, H2 콘솔, 임시 인메모리 계정 설정 |
| `src/main/java/org/example/secadv/common/` | 공통 클래스가 들어갈 패키지 (빈 채로 생성) |
| `src/main/java/org/example/secadv/config/` | 설정 클래스가 들어갈 패키지 (빈 채로 생성) |
| `src/main/java/org/example/secadv/user/` | 회원 도메인 패키지 (빈 채로 생성) |
| `src/main/java/org/example/secadv/board/` | 게시판 도메인 패키지 (빈 채로 생성) |

## 1. `application.yaml` 작성

기존에는 `spring.application.name`만 있었다. 여기에 DB, JPA, Thymeleaf, H2 콘솔, 임시 로그인 계정 설정을 추가한다.

```yaml
spring:
  application:
    name: sec-adv

  datasource:
    url: jdbc:h2:mem:secadv
    driver-class-name: org.h2.Driver
    username: sa
    password:

  jpa:
    hibernate:
      ddl-auto: create-drop
    properties:
      hibernate:
        format_sql: true
    open-in-view: false

  h2:
    console:
      enabled: true
      path: /h2-console

  thymeleaf:
    cache: false

  security:
    user:
      name: admin
      password: admin1234
      roles: ADMIN
```

각 설정이 하는 일을 짚어보자.

- `datasource.url: jdbc:h2:mem:secadv` — `secadv`라는 이름의 인메모리 DB를 쓴다. 이름을 고정해두는 이유는 H2 콘솔에서 접속할 때 같은 이름으로 찾아가야 하기 때문이다.
- `jpa.hibernate.ddl-auto: create-drop` — 애플리케이션이 시작할 때 엔티티 기준으로 테이블을 새로 만들고, 종료할 때 지운다. 실습처럼 매번 깨끗한 상태로 시작하고 싶을 때 편하다.
- `jpa.properties.hibernate.format_sql: true` — 콘솔에 출력되는 SQL을 보기 좋게 줄바꿈해준다.
- `h2.console.enabled: true` + `path: /h2-console` — 브라우저에서 `/h2-console` 경로로 DB 내용을 직접 조회할 수 있는 웹 콘솔을 켠다.
- `thymeleaf.cache: false` — 템플릿을 수정하면 재시작 없이 바로 반영되도록 캐시를 끈다. 실습 중에는 편하지만 운영 환경에서는 켜두는 게 정상이다.
- `security.user.name/password/roles` — Spring Security가 자동으로 만들어주는 임시 인메모리 계정이다. 지금은 이것 하나로 로그인을 확인하고, STEP 02부터 DB 기반 계정으로 대체해나간다.

> **예고**: H2 콘솔 화면은 내부적으로 `<frame>`을 사용한다. 나중에 STEP 07에서 `SecurityConfig`를 직접 작성하게 되면, Spring Security의 기본 설정이 프레임 사용을 막고 있어서 H2 콘솔 화면이 깨지는 문제가 생긴다. 그때 `headers().frameOptions()` 관련 설정을 추가해서 해결할 것이다. 지금은 아직 `SecurityConfig`가 없고 Spring Boot의 기본 자동 구성만 동작하는 상태라 별도 설정 없이도 H2 콘솔이 잘 열린다.

## 2. 패키지 뼈대 생성

앞으로 코드를 채워 넣을 4개 패키지를 미리 만들어둔다. 아직 클래스가 없어도 되고, IDE에서 빈 패키지로 두거나 `.gitkeep` 없이 디렉터리만 만들어도 된다.

```
src/main/java/org/example/secadv/
├── common/
├── config/
├── user/
└── board/
```

각 패키지의 역할은 STEP 00에서 본 것과 같다.

- `common` — `BaseTimeEntity` 등 여러 도메인이 공유하는 클래스.
- `config` — `SecurityConfig`, `JpaAuditingConfig` 등 설정 클래스.
- `user` — 회원 엔티티, 리포지토리, 서비스, 컨트롤러, DTO, `UserDetails` 구현체.
- `board` — 게시판 엔티티, 리포지토리, 서비스, 컨트롤러, DTO.

## 동작 확인

1. 애플리케이션을 실행한다.
2. 콘솔 로그에 `spring.security.user.name`으로 지정한 계정(`admin`)의 비밀번호가 출력되지 않는지 확인한다. `application.yaml`에 직접 비밀번호를 지정했기 때문에, 자동 생성 비밀번호를 알려주는 로그(`Using generated security password`)는 뜨지 않는다.
3. 브라우저에서 `http://localhost:8080/`에 접속한다. 별도로 만든 페이지가 없으므로 Spring Security가 기본으로 제공하는 로그인 폼(`/login`)으로 리다이렉트되는 것을 확인한다.
4. `application.yaml`에 설정한 `admin` / `admin1234`로 로그인이 되는지 확인한다.
5. 새 브라우저 탭에서 `http://localhost:8080/h2-console`에 접속한다.
6. 로그인 화면에서 **JDBC URL**을 `jdbc:h2:mem:secadv`로 맞춰서 입력하고(User Name: `sa`, Password: 빈 값), Connect를 누른다. 접속에 성공하면 왼쪽 트리에 아직 아무 테이블도 없는 빈 DB 화면이 보인다. 테이블은 STEP 02에서 엔티티를 만들면 생긴다.

## 정리

- `application.yaml`에 DB, JPA, Thymeleaf, H2 콘솔, 임시 로그인 계정 설정을 채워 넣고 폼 로그인과 H2 콘솔 접속을 확인했다.
- `spring.security.user.*`로 만드는 인메모리 계정은 **딱 1개**만 만들 수 있고, **애플리케이션을 재시작하면 사라지며**, 코드로 권한을 바꾸거나 계정을 추가할 방법이 없다. 회원가입 기능이나 여러 회원, 역할별 권한 구분을 구현하려면 이 방식으로는 불가능하다.
- 그래서 다음 STEP부터는 회원 정보를 DB 테이블로 관리하는 방향으로 옮겨간다. STEP 02에서 `UserAccount` 엔티티를 만들면서 시작한다.
- 앞으로 코드를 채워 넣을 `common`, `config`, `user`, `board` 패키지 뼈대를 만들어뒀다.

## 다음 단계
- [STEP 02. 회원 엔티티와 JPA Auditing](./02-user-entity.md)
