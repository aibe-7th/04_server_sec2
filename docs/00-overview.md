# STEP 00. 실습 개요와 진행 순서

## 목표
- 이 실습 전체가 무엇을 만드는지, 어떤 순서로 진행되는지 파악한다.
- 실습에서 다루지 않는 범위(제외 범위)를 명확히 한다.
- 실습을 따라가기 위해 필요한 전제 지식을 확인한다.
- 개발 환경과 최종 패키지 구조를 미리 눈에 익힌다.

## 이 실습이 만드는 것

`application.yaml`에 계정 하나만 박아둔 인메모리 로그인에서 출발해서, 아래 순서로 점점 실무에 가까운 인증·인가 구조로 확장한다.

1. **회원(User) 파트** — 회원 정보를 DB에 저장하고, 비밀번호를 해시로 관리하고, `UserDetails`로 Spring Security와 DB를 연결한다. 회원가입·내 정보 조회·닉네임/비밀번호 변경·회원 탈퇴(논리 삭제)까지 만든다.
2. **인가(Authorization) 파트** — 로그인한 회원 정보를 화면과 컨트롤러에서 다루는 법을 익히고, 경로 단위 역할 기반 인가(RBAC)를 적용한다. 이어서 게시판 CRUD를 만들고, "내 글만 수정·삭제할 수 있다"는 작성자 권한 검증과 403 예외 처리를 붙인다.
3. **소셜 로그인 파트** — OAuth2 인가 코드 흐름의 원리를 이해하고, Google·Kakao 소셜 로그인을 연동해서 기존 회원 시스템과 통합한다.

## 제외 범위

이 실습은 아래 주제를 다루지 않는다. 실무에서는 중요하지만 범위를 넓히면 핵심 흐름이 흐려지기 때문에 의도적으로 뺐다.

- **JWT / 토큰 기반 인증** — 세션 기반 인증만 다룬다.
- **이메일 인증** — 회원가입 시 이메일 인증 절차는 만들지 않는다.
- **세밀한 권한 문자열 설계** — `ROLE_USER`, `ROLE_ADMIN` 두 단계만 쓰고, 리소스별 세부 권한(permission) 체계는 다루지 않는다.
- **테스트 자동화** — JUnit/MockMvc 등 테스트 코드는 작성하지 않는다. 모든 동작 확인은 브라우저와 H2 콘솔로 눈으로 한다.

## 전제 지식

다음을 이미 알고 있다고 가정한다.

- **Spring MVC 기본** — `@Controller`, `@RequestMapping` 계열 어노테이션, Thymeleaf로 화면을 렌더링하는 흐름.
- **JPA 기본** — `@Entity`, `@Repository`, 연관관계 매핑(`@ManyToOne` 등)의 개념.
- **Security 필터 체인 개요** — 요청이 `SecurityFilterChain`을 통과하며 인증·인가가 이뤄진다는 큰 그림. 필터 하나하나의 세부 동작은 실습을 진행하며 채워나간다.

## 개발 환경

| 항목 | 값 |
| --- | --- |
| 언어 | Java 17 |
| 프레임워크 | Spring Boot 4.1.0 |
| 빌드 도구 | Gradle |
| DB | H2 (인메모리) |
| 뷰 템플릿 | Thymeleaf |
| 보일러플레이트 축소 | Lombok |

`build.gradle`은 프로젝트에 이미 아래와 같이 구성되어 있고, 실습 중 새로 추가하지 않는다.

```groovy
plugins {
    id 'java'
    id 'org.springframework.boot' version '4.1.0'
    id 'io.spring.dependency-management' version '1.1.7'
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(17)
    }
}

dependencies {
    implementation 'org.springframework.boot:spring-boot-h2console'
    implementation 'org.springframework.boot:spring-boot-starter-data-jpa'
    implementation 'org.springframework.boot:spring-boot-starter-security'
    implementation 'org.springframework.boot:spring-boot-starter-security-oauth2-client'
    implementation 'org.springframework.boot:spring-boot-starter-thymeleaf'
    implementation 'org.springframework.boot:spring-boot-starter-validation'
    implementation 'org.springframework.boot:spring-boot-starter-webmvc'
    implementation 'org.thymeleaf.extras:thymeleaf-extras-springsecurity6'
    compileOnly 'org.projectlombok:lombok'
    developmentOnly 'org.springframework.boot:spring-boot-devtools'
    runtimeOnly 'com.h2database:h2'
    annotationProcessor 'org.projectlombok:lombok'
    // test 의존성 다수 (실습에서는 사용하지 않음)

    // STEP 03에서 추가한다. Argon2PasswordEncoder / SCryptPasswordEncoder의 알고리즘 구현체.
    implementation 'org.bouncycastle:bcprov-jdk18on:1.80'
}
```

실습을 시작할 때 필요한 의존성은 마지막 한 줄(BouncyCastle)을 빼면 전부 갖춰져 있다. 이 한 줄은 STEP 03에서 비밀번호 해시 알고리즘을 Argon2id로 지정할 때 추가한다.

Spring Boot 4.x부터 스타터 이름이 바뀐 부분이 있으니 눈여겨보자.

- `spring-boot-starter-web` → **`spring-boot-starter-webmvc`**
- `spring-boot-starter-oauth2-client` → **`spring-boot-starter-security-oauth2-client`**
- H2 콘솔 자동 구성이 `spring-boot-starter-data-jpa`가 아니라 **`spring-boot-h2console`**이라는 별도 스타터로 분리됐다.

이 실습 문서 전체에서 의존성을 언급할 때는 항상 이 Boot 4.x 이름을 기준으로 쓴다.

## 전체 STEP 목록

| STEP | 파일 | 요약 |
| --- | --- | --- |
| 00 | [00-overview.md](./00-overview.md) | 실습 개요와 진행 순서 (이 문서) |
| 01 | [01-project-setup.md](./01-project-setup.md) | 프로젝트 초기 설정, `application.yaml` 작성, 폼 로그인 기본 동작 확인 |
| 02 | [02-user-entity.md](./02-user-entity.md) | `UserAccount` 엔티티, `Role`, JPA Auditing 설정 |
| 03 | [03-password-encoder.md](./03-password-encoder.md) | 비밀번호 해시와 `PasswordEncoder` |
| 04 | [04-userdetails.md](./04-userdetails.md) | `UserDetails`로 DB 인증을 Security와 연결 |
| 05 | [05-signup-and-crud.md](./05-signup-and-crud.md) | 회원가입, 회원 CRUD, 논리 삭제(탈퇴) |
| 06 | [06-auth-principal-and-view.md](./06-auth-principal-and-view.md) | 로그인 회원 정보 활용과 화면 분기 |
| 07 | [07-rbac.md](./07-rbac.md) | 경로 단위 역할 기반 인가(RBAC) |
| 08 | [08-board-crud.md](./08-board-crud.md) | 게시판 CRUD와 작성자 매핑 |
| 09 | [09-author-authorization.md](./09-author-authorization.md) | 작성자 권한 검증과 예외 처리 |
| 10 | [10-oauth2-basics.md](./10-oauth2-basics.md) | OAuth2 원리와 클라이언트 구성 |
| 11 | [11-oauth2-google-kakao.md](./11-oauth2-google-kakao.md) | Google·Kakao 소셜 로그인 연동 |

## 최종 패키지 구조

모든 STEP을 마치면 아래와 같은 패키지 구조가 완성된다.

```
org.example.secadv
├── SecAdvApplication.java
├── common
│   └── BaseTimeEntity.java
├── config
│   ├── JpaAuditingConfig.java
│   └── SecurityConfig.java
├── user
│   ├── UserAccount.java
│   ├── Role.java
│   ├── AuthProvider.java
│   ├── UserAccountRepository.java
│   ├── UserAccountService.java
│   ├── UserAccountController.java
│   ├── CustomUserDetails.java
│   ├── CustomUserDetailsService.java
│   ├── CustomOAuth2User.java
│   └── dto
│       └── (회원가입/닉네임/비밀번호 변경용 DTO)
└── board
    ├── Board.java
    ├── BoardRepository.java
    ├── BoardService.java
    ├── BoardController.java
    └── dto
        └── (게시글 작성/수정용 DTO)
```

## 전체 흐름

세 파트가 어떻게 이어지는지 한눈에 보면 다음과 같다.

```mermaid
flowchart LR
    subgraph P1["회원 파트"]
        A[인메모리 계정 1개] --> B[UserAccount 엔티티 + DB 저장]
        B --> C[PasswordEncoder로 비밀번호 해시]
        C --> D[UserDetails로 DB 인증 연결]
        D --> E[회원가입 / 회원 CRUD / 탈퇴]
    end
    subgraph P2["인가 파트"]
        E --> F[로그인 회원 정보로 화면 분기]
        F --> G[경로 단위 RBAC]
        G --> H[게시판 CRUD]
        H --> I[작성자 권한 검증 + 403 처리]
    end
    subgraph P3["소셜 로그인 파트"]
        I --> J[OAuth2 원리 학습]
        J --> K[Google / Kakao 연동]
    end
```

## 다음 단계
- [STEP 01. 프로젝트 초기 설정과 폼 로그인 확인](./01-project-setup.md)
