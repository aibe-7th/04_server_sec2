# STEP 02. 회원 엔티티와 JPA Auditing

## 목표
- 회원 엔티티 이름을 `UserAccount`로 정한 이유를 이해한다.
- 생성/수정 시각을 자동으로 채워주는 `BaseTimeEntity`와 JPA Auditing을 설정한다.
- 역할을 표현하는 `Role` enum과 `ROLE_` 접두사 규약을 이해한다.
- `UserAccount` 엔티티를 설계하고, 왜 `Long id`와 `UUID uuid`를 동시에 두는지 이해한다.
- `roles` 컬렉션을 별도 테이블에 매핑하는 방법과 `EnumType.STRING`을 쓰는 이유를 이해한다.
- `UserAccountRepository`를 만들고 아이디 중복 방지 전략을 이해한다.

## 사전 조건
- STEP 01에서 `application.yaml`에 H2/JPA 설정을 마쳤고, `common`/`config`/`user`/`board` 패키지 뼈대가 있다.
- 폼 로그인과 H2 콘솔 접속을 확인했다.

## 이번 단계에서 만드는 파일

| 경로 | 설명 |
| --- | --- |
| `src/main/java/org/example/secadv/common/BaseTimeEntity.java` | 생성/수정 시각 공통 필드 |
| `src/main/java/org/example/secadv/config/JpaAuditingConfig.java` | JPA Auditing 활성화 설정 |
| `src/main/java/org/example/secadv/user/Role.java` | 역할 enum |
| `src/main/java/org/example/secadv/user/UserAccount.java` | 회원 엔티티 |
| `src/main/java/org/example/secadv/user/UserAccountRepository.java` | 회원 리포지토리 |

## 1. 엔티티 이름을 `UserAccount`로 정하는 이유

가장 먼저 떠오르는 이름은 `User`지만, 이 이름은 실무에서 흔히 문제가 된다.

| 후보 이름 | 문제점 |
| --- | --- |
| `User` | `org.springframework.security.core.userdetails.User`와 이름이 겹쳐서 import가 헷갈리고 혼동하기 쉽다 |
| `user` (테이블명) | 여러 RDB(MySQL 등)에서 `USER`가 예약어라 그대로 테이블명으로 쓰면 쿼리마다 이스케이프가 필요하다 |
| `UserAccount` | 두 문제를 모두 피한다. 이 실습에서 채택하는 이름 |

## 2. `BaseTimeEntity`와 JPA Auditing

여러 엔티티가 공통으로 갖는 "언제 만들어졌고 언제 마지막으로 수정됐는지"를 매번 직접 관리하는 대신, JPA Auditing 기능에 맡긴다.

```java
package org.example.secadv.common;

import java.time.Instant;

import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import jakarta.persistence.Column;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.MappedSuperclass;
import lombok.Getter;

@Getter
@MappedSuperclass
@EntityListeners(AuditingEntityListener.class)
public abstract class BaseTimeEntity {

    @CreatedDate
    @Column(updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(insertable = false)
    private Instant updatedAt;
}
```

- `@MappedSuperclass` — 이 클래스 자체는 테이블이 되지 않고, 상속한 엔티티의 테이블에 필드만 컬럼으로 합쳐진다.
- `@EntityListeners(AuditingEntityListener.class)` — 엔티티가 저장(`persist`)되거나 수정(`update`)될 때 `@CreatedDate`, `@LastModifiedDate` 필드를 자동으로 채워주는 리스너를 등록한다.
- `createdAt`은 `@Column(updatable = false)`로 처음 저장 이후에는 절대 바뀌지 않도록 막고, `updatedAt`은 `@Column(insertable = false)`로 최초 insert 시점에는 값을 넣지 않고 이후 update 시점부터 채워지게 한다.

주의할 점은, `@EntityListeners` 선언만으로는 Auditing이 동작하지 않는다는 것이다. 이 리스너가 실제로 값을 채우려면 애플리케이션 어딘가에서 JPA Auditing 기능 자체를 켜줘야 한다. 그 역할을 하는 것이 아래 설정 클래스다.

```java
package org.example.secadv.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

@Configuration
@EnableJpaAuditing
public class JpaAuditingConfig {
}
```

`@EnableJpaAuditing`을 붙인 설정 클래스가 컴포넌트 스캔에 포함되어야 `@CreatedDate`/`@LastModifiedDate`가 실제로 동작한다.

## 3. `Role` enum

```java
package org.example.secadv.user;

public enum Role {

    USER, ADMIN;

    public String key() {
        return "ROLE_" + name();
    }
}
```

Spring Security는 `hasRole("ADMIN")`처럼 역할을 검사할 때 내부적으로 `"ROLE_" + 역할명`이라는 문자열(`GrantedAuthority`)을 기대한다. 이 접두사를 데이터로 들고 있으면 실수로 빠뜨리기 쉽기 때문에, enum 값 자체(`USER`, `ADMIN`)에는 접두사를 붙이지 않고 `key()` 메서드에서만 `"ROLE_"`을 붙이는 규약을 쓴다. DB에는 접두사 없는 `USER`/`ADMIN`이 저장되고, Security에 권한을 넘길 때만 `key()`를 거쳐 `ROLE_USER`/`ROLE_ADMIN`으로 변환한다. `CustomUserDetails`가 권한 목록을 만들 때 이 `key()`를 사용한다 (STEP 04에서 다룬다).

## 4. `UserAccount` 엔티티

이번 STEP에서는 로컬 회원가입에 필요한 필드만 정의한다. `email`, `provider`, `providerId`는 소셜 로그인을 다루는 STEP 11에서 추가한다.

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
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "user_account")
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

    @Column(nullable = false)
    private String password;

    @Column(nullable = false)
    private String nickname;

    @Column(nullable = false)
    private boolean enabled;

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
                .build();
        userAccount.roles.add(Role.USER);
        return userAccount;
    }

    public void changeNickname(String nickname) {
        this.nickname = nickname;
    }

    public void changePassword(String encodedPassword) {
        this.password = encodedPassword;
    }

    public void withdraw() {
        this.enabled = false;
    }

    public Set<Role> getRoles() {
        return Collections.unmodifiableSet(roles);
    }
}
```

### Lombok 어노테이션 역할

| 어노테이션 | 역할 |
| --- | --- |
| `@Getter` | 모든 필드의 getter를 생성한다. 세터는 만들지 않는다 |
| `@NoArgsConstructor(access = AccessLevel.PROTECTED)` | JPA가 프록시/리플렉션으로 엔티티를 생성할 때 필요한 기본 생성자를, 외부에서는 직접 못 쓰도록 `protected`로 열어둔다 |
| `@AllArgsConstructor(access = AccessLevel.PRIVATE)` + `@Builder` | 모든 필드를 받는 생성자를 `private`으로 숨기고, `@Builder`를 통해서만 객체를 만들게 강제한다 |
| `@Builder.Default` | 빌더를 쓸 때 필드를 지정하지 않으면 `new HashSet<>()`로 초기화되도록 기본값을 유지한다 (안 붙이면 빌더 사용 시 `null`이 된다) |

### 정적 팩토리 `register`

`register(username, encodedPassword, nickname)`은 새 회원을 만드는 유일한 진입점이다. `uuid`를 발급하고, `roles`에 `Role.USER`를 기본으로 넣고, `enabled`를 `true`로 시작한다.

파라미터 이름을 `password`가 아니라 **`encodedPassword`**로 지은 것은 의도적이다. 이름 자체가 "이미 해시된 값을 넘겨라"는 계약을 코드로 드러낸다. `UserAccountService`가 평문 비밀번호를 `PasswordEncoder`로 인코딩한 뒤 이 메서드에 넘기게 되며, 이 흐름은 STEP 03에서 다룬다.

### `changeNickname()` / `changePassword()`

회원 정보 수정에 쓰는 상태 변경 메서드다. `changePassword`도 `register`와 마찬가지로 파라미터명이 `encodedPassword`라서, 평문이 그대로 들어올 여지를 이름에서부터 없앤다. "현재 비밀번호가 맞는지" 확인하는 책임은 엔티티가 아니라 서비스 계층에 있고, 실제 사용은 STEP 05에서 다룬다.

### `withdraw()`

지금 단계에서는 `enabled`를 `false`로 바꾸는 것까지만 한다. 탈퇴 회원을 로그인·조회에서 어떻게 제외할지 등 논리 삭제의 나머지 부분은 STEP 05에서 완성한다.

### 세터를 만들지 않는 이유

세터를 열어두면 엔티티 상태가 어디서든 임의로 바뀔 수 있어서, "왜 이 값이 바뀌었는지"를 추적하기 어려워진다. 대신 `register`, `withdraw`처럼 의도가 드러나는 메서드로만 상태를 바꾸게 하면, 엔티티 자체가 "이 객체에 허용된 행동 목록"을 코드로 보여주는 문서 역할을 한다.

### `getRoles()`가 `unmodifiableSet`을 반환하는 이유

Lombok `@Getter`가 만들어주는 기본 getter는 필드 참조를 그대로 반환한다. 그러면 호출한 쪽에서 `userAccount.getRoles().add(Role.ADMIN)`처럼 엔티티 내부 컬렉션을 직접 조작해서, `register`/`withdraw` 같은 의도 있는 메서드를 거치지 않고도 권한을 몰래 바꿀 수 있게 된다. 이를 막기 위해 `getRoles()`를 직접 오버라이드해서 `Collections.unmodifiableSet(roles)`로 감싼 읽기 전용 뷰를 반환한다.

## 5. 이중 식별자 전략: `id` vs `uuid`

| 구분 | `Long id` | `UUID uuid` |
| --- | --- | --- |
| 용도 | 내부 PK | 외부 노출용 식별자 |
| 특징 | 순차 증가, 조인·인덱스에 유리 | 무작위, 값만으로 다음/이전 값을 추정 불가 |
| 노출 범위 | 외부에 노출하지 않는다 (URL, API 응답 등에 쓰지 않음) | URL, API 응답 등 외부에 노출해도 되는 값 |
| 이유 | `id=1`, `id=2`처럼 값이 연속적이면 다른 회원의 정보를 순차적으로 추측·접근당할 위험이 있다 | 값을 안다고 추측이 쉬워지지 않는다 |

주의할 점은, `uuid`를 쓴다고 해서 인가(authorization) 검사를 생략해도 되는 것은 **아니라는** 것이다. `uuid`는 "값을 추측하기 어렵게" 만들 뿐이지, "이 회원이 이 리소스에 접근할 권한이 있는지"는 별도로 검사해야 한다. 이 둘을 혼동하지 않는 것이 중요하다.

## 6. `roles` 필드 매핑 상세

```java
@ElementCollection(fetch = FetchType.EAGER)
@CollectionTable(name = "user_account_roles", joinColumns = @JoinColumn(name = "user_account_id"))
@Enumerated(EnumType.STRING)
private Set<Role> roles = new HashSet<>();
```

- **`@ElementCollection(fetch = FetchType.EAGER)`** — `roles`는 `UserAccount`가 아닌 값(엔티티가 아닌 단순 값의 컬렉션)이다. `EAGER`로 지정하는 이유는, 로그인할 때마다 권한 목록이 즉시 필요하기 때문이다. `LAZY`로 두면 영속성 컨텍스트가 끝난 뒤(세션 밖에서) `roles`에 접근할 때 `LazyInitializationException`이 터질 수 있는데, 인증 시점에는 트랜잭션이 이미 끝나 있는 경우가 많아 이 문제를 피하기 위해 `EAGER`를 쓴다.
- **`@CollectionTable`** — 관계형 DB는 한 컬럼에 컬렉션을 직접 저장할 수 없다. 그래서 `roles`를 저장할 별도 테이블(`user_account_roles`)을 만들고, `user_account_id` 외래키로 원래 회원과 연결한다.
- **`@Enumerated(EnumType.STRING)`** — enum 값을 DB에 저장할 때 문자열로 저장할지, 순서 번호(ordinal)로 저장할지 정한다.

| 구분 | `EnumType.STRING` | `EnumType.ORDINAL` |
| --- | --- | --- |
| 저장 형태 | `"USER"`, `"ADMIN"` 문자열 | `0`, `1` 같은 순서 번호 |
| 가독성 | DB를 직접 봐도 값을 바로 알 수 있다 | 숫자만 봐서는 무슨 역할인지 알 수 없다 |
| enum 순서 변경 시 | 안전하다. 이름이 바뀌지 않는 한 문제없다 | **위험하다.** enum 선언 순서를 바꾸거나 중간에 값을 추가하면, 기존에 저장된 숫자가 다른 역할을 가리키게 되어 권한이 조용히 뒤바뀔 수 있다 |

이런 이유로 이 실습에서는 항상 `EnumType.STRING`을 쓴다.

## 7. `UserAccountRepository`

```java
package org.example.secadv.user;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface UserAccountRepository extends JpaRepository<UserAccount, Long> {

    Optional<UserAccount> findByUsername(String username);

    Optional<UserAccount> findByUuid(UUID uuid);

    boolean existsByUsername(String username);
}
```

- `findByUsername` — 로그인 시 `CustomUserDetailsService`가 사용한다 (STEP 04).
- `findByUuid` — 외부에 노출되는 식별자로 회원을 조회할 때 사용한다.
- `existsByUsername` — 회원가입 시 아이디 중복 여부를 미리 확인할 때 사용한다.

### 중복 아이디에 대한 이중 방어선

아이디 중복 방지는 두 겹으로 처리한다.

1. **서비스 계층의 사전 검사** — 회원가입 로직에서 `existsByUsername`으로 미리 확인하고, 중복이면 바로 사용자에게 안내한다 (STEP 05).
2. **DB unique 제약** — `UserAccount.username` 컬럼에 걸어둔 `unique = true` 제약이 최종 방어선이다. 동시에 같은 아이디로 두 요청이 들어오는 경합(race condition) 상황에서는 사전 검사만으로 중복을 완전히 막을 수 없는데, 이때 DB 제약이 두 번째 insert를 막아준다.

두 방어선 중 하나만 있으면 부족하다. 사전 검사만 있으면 경합 상황에서 뚫릴 수 있고, DB 제약만 있으면 사용자에게 친절한 에러 메시지를 주기 어렵다.

## 동작 확인

1. 애플리케이션을 실행한다. `jpa.hibernate.ddl-auto: create-drop` 설정 덕분에 엔티티 기준으로 테이블이 자동 생성된다.
2. 콘솔에 출력되는 SQL 로그(`format_sql: true`로 보기 좋게 정렬됨)에서 `create table user_account`, `create table user_account_roles` 구문이 실행되는 것을 확인한다.
3. 브라우저에서 `http://localhost:8080/h2-console`에 접속하고, JDBC URL을 `jdbc:h2:mem:secadv`로 맞춰 접속한다.
4. 왼쪽 테이블 트리에서 `USER_ACCOUNT`, `USER_ACCOUNT_ROLES` 테이블이 생성되어 있는지 확인한다.
5. `USER_ACCOUNT` 테이블을 펼쳐서 `ID`, `UUID`, `USERNAME`, `PASSWORD`, `NICKNAME`, `ENABLED`, `CREATED_AT`, `UPDATED_AT` 컬럼이 있는지 확인한다.
6. `USER_ACCOUNT_ROLES` 테이블을 펼쳐서 `USER_ACCOUNT_ID`, `ROLES` 컬럼이 있는지 확인한다.

아직 회원가입 화면이나 `UserAccountService`가 없으므로 실제 데이터가 들어있지는 않다. 데이터를 넣고 확인하는 것은 STEP 05에서 회원가입을 구현한 뒤 진행한다.

## 정리

- `User`/`user` 이름 충돌을 피해 엔티티명을 `UserAccount`로 정했다.
- `BaseTimeEntity` + `@EnableJpaAuditing`으로 생성/수정 시각을 자동 관리하는 구조를 만들었다.
- `Role` enum은 `ROLE_` 접두사를 `key()`에서만 붙이는 규약을 따른다.
- `UserAccount`는 세터 없이 `register`/`withdraw` 같은 의도 있는 메서드로만 상태를 바꾸며, 내부 PK(`id`)와 외부 노출용 식별자(`uuid`)를 분리해서 갖는다.
- `roles`는 `@ElementCollection` + 별도 테이블 + `EnumType.STRING`으로 안전하게 매핑했다.

## 다음 단계
- [STEP 03. 비밀번호 해시와 PasswordEncoder](./03-password-encoder.md)
