# STEP 03. 비밀번호 해시와 PasswordEncoder

## 목표
- 비밀번호를 "암호화"가 아니라 "해시"로 저장해야 하는 이유를 이해한다.
- salt와 레인보우 테이블, work factor 개념을 이해한다.
- bcrypt / scrypt / Argon2id의 차이를 비교한다.
- `SecurityConfig`를 만들고 `PasswordEncoder` 빈을 등록한다.

## 사전 조건
- STEP 02에서 `UserAccount` 엔티티, `Role`, `UserAccountRepository`, JPA Auditing 설정이 완성돼 있다.
- `application.yaml`에는 여전히 STEP 01에서 넣은 임시 `spring.security.user.*` 계정이 남아 있다.

## 이번 단계에서 만드는 파일
| 경로 | 설명 |
| --- | --- |
| `src/main/java/org/example/secadv/config/SecurityConfig.java` | `PasswordEncoder` 빈만 선언 (필터 체인은 STEP 07) |

## 1. 암호화가 아니라 해시인 이유

비밀번호는 "암호화(encryption)"가 아니라 "해시(hash)"로 저장한다. 암호화는 키만 있으면 원문으로 되돌릴 수 있는 양방향 변환이라서, 서버 어딘가에 저장된 키 하나가 유출되면 저장된 비밀번호 전부가 그대로 드러난다.

해시는 원문 → 결과값으로 가는 한 방향 계산만 가능하고, 결과값에서 원문을 복원할 수 없다. 로그인 검증도 "저장된 해시를 복호화해서 비교"하는 게 아니라 "입력값을 같은 방식으로 다시 해시해서 저장된 값과 일치하는지"만 확인한다. 즉 서버는 사용자의 실제 비밀번호를 알 필요도, 저장할 필요도 없다.

## 2. salt와 레인보우 테이블

같은 비밀번호를 해시하면 항상 같은 결과가 나온다는 점을 이용해, 공격자는 흔한 비밀번호들을 미리 해시해 둔 표(레인보우 테이블)를 만들어 두고 유출된 해시값과 대조해 원문을 역추적한다.

salt는 사용자마다 다르게 붙이는 임의의 값이다. 같은 비밀번호라도 salt가 다르면 해시 결과가 달라지므로, 미리 계산해 둔 표를 재사용할 수 없게 만든다. bcrypt/scrypt/Argon2 계열은 알고리즘 내부에서 salt를 자동으로 생성해 결과 문자열에 함께 담아준다.

MD5, SHA-256 같은 범용 해시 함수는 애초에 "빠르게 계산되는 것"이 설계 목표다. 그런데 비밀번호 저장에는 이게 단점이 된다. 계산이 빠를수록 공격자가 초당 시도할 수 있는 대입 횟수도 늘어나기 때문에, 이런 알고리즘은 비밀번호 저장에 부적합하다.

## 3. work factor와 알고리즘 비교

work factor(비용 계수)는 해시 계산을 의도적으로 느리고 무겁게 만드는 파라미터다. 로그인 한 번의 지연은 사람이 느끼지 못할 수준(수십~수백 ms)이지만, 공격자가 초당 수십억 번 시도하는 무차별 대입 공격에서는 이 지연이 그대로 곱해져 현실적으로 뚫기 어려운 비용을 만든다.

| 알고리즘 | 비용 방식 | 한계 |
| --- | --- | --- |
| bcrypt | CPU 연산 반복 횟수(cost factor) | 메모리 사용량이 적어 GPU/ASIC 병렬화에 상대적으로 약함 |
| scrypt | CPU + 메모리 사용량을 함께 요구 | 파라미터 튜닝이 까다롭고 구현체별 차이가 큼 |
| Argon2id | CPU + 메모리 + 병렬도를 모두 요구, 최신 설계 | 상대적으로 신생 표준이라 레거시 시스템 지원이 적음 |

셋 다 "느리게 만들어서 대입 비용을 키운다"는 목적은 같고, 최근 신규 프로젝트에는 Argon2id가 권장되는 추세다. 이 실습도 **Argon2id를 기본 인코딩 알고리즘으로 쓰되, bcrypt와 scrypt로 저장된 해시도 그대로 검증할 수 있게** 구성한다.

## 4. scrypt·Argon2 사용을 위한 의존성 추가

Spring Security의 `SCryptPasswordEncoder`와 `Argon2PasswordEncoder`는 알고리즘 구현을 BouncyCastle에 위임한다. bcrypt는 Spring Security 안에 구현이 들어 있어 추가 의존성이 없지만, 이 둘은 BouncyCastle이 클래스패스에 없으면 빈을 만드는 순간 `NoClassDefFoundError`가 난다.

```groovy
dependencies {
    // Argon2PasswordEncoder / SCryptPasswordEncoder가 내부적으로 사용하는 구현체.
    // Spring Boot BOM이 관리하지 않는 의존성이라 버전을 직접 명시한다.
    implementation 'org.bouncycastle:bcprov-jdk18on:1.80'
}
```

`bcprov-jdk18on`은 JDK 1.8 이상을 대상으로 하는 BouncyCastle provider 아티팩트다. Spring Boot의 의존성 관리 대상이 아니라서 버전을 생략하면 해석에 실패하므로 반드시 버전까지 적는다.

## 5. SecurityConfig와 PasswordEncoder 빈

이번 STEP에서 `SecurityConfig` 클래스를 처음 만든다. 지금은 `PasswordEncoder` 빈 하나만 선언하고, `SecurityFilterChain`(로그인 폼, 경로별 인가 규칙)은 STEP 07에서 다룬다.

`PasswordEncoderFactories.createDelegatingPasswordEncoder()`를 그대로 쓰면 인코딩 알고리즘이 bcrypt로 고정된다. 대신 `DelegatingPasswordEncoder`를 직접 조립해서 **새로 저장할 알고리즘만 Argon2id로 지정**한다.

```java
package org.example.secadv.config;

import java.util.HashMap;
import java.util.Map;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.crypto.scrypt.SCryptPasswordEncoder;

@Configuration
public class SecurityConfig {

    // 새로 저장하는 비밀번호에 사용할 알고리즘 식별자.
    // 이 값만 바꾸면 그때부터 저장되는 해시의 접두사가 바뀌고, 기존 해시는 각자의 접두사로 계속 검증된다.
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

`defaultsForSpringSecurity_v5_8()`은 Spring Security가 5.8 시점에 정한 권장 파라미터(Argon2id: 메모리 16MB, 반복 3회, 병렬도 1 / scrypt: N=65536, r=8, p=1)를 그대로 쓰겠다는 뜻이다. 파라미터를 직접 정하는 생성자도 있지만, 근거 없이 값을 낮추면 보안이 약해지고 높이면 로그인이 느려지므로 기본값에서 출발하는 편이 안전하다.

`Map`에 세 개를 모두 등록하는 이유는 **검증 때문**이다. 인코딩은 `ENCODING_ID`가 가리키는 하나만 쓰지만, DB에 `{bcrypt}`로 저장된 예전 해시를 로그인 시 검증하려면 그 알고리즘도 맵에 있어야 한다. 맵에 없는 접두사를 만나면 검증이 실패한다.

## 6. 알고리즘 전환은 어떻게 일어나는가

`ENCODING_ID`를 `"bcrypt"`에서 `"argon2"`로 바꾸는 순간, 그 뒤로 가입하거나 비밀번호를 바꾸는 회원의 해시는 `{argon2}...` 형태로 저장된다. 이미 `{bcrypt}...`로 저장된 회원은 아무 일도 일어나지 않는다. 그래서 한 컬럼 안에 두 알고리즘의 해시가 섞이게 되는데, 접두사가 있으므로 `matches()`는 각 행마다 알맞은 알고리즘을 골라 검증한다.

- **일괄 재해싱은 불가능하다**: 해시는 단방향이라 DB에 있는 값만 보고 새 알고리즘으로 다시 계산할 수 없다. 원문 비밀번호를 알아야 하는데, 그 값은 어디에도 저장돼 있지 않다.
- **전환 시점은 로그인 순간뿐이다**: 로그인 때만 원문이 잠깐 서버 메모리에 있으므로, 이때 새 알고리즘으로 다시 인코딩해 저장하는 것이 유일한 방법이다.
- **`upgradeEncoding(encodedPassword)`**: `DelegatingPasswordEncoder`는 저장된 해시의 접두사가 `ENCODING_ID`와 다르면 이 메서드가 `true`를 반환한다. 인증 성공 직후 이 값을 확인해 재인코딩하면 회원들이 로그인할 때마다 조금씩 새 알고리즘으로 옮겨간다.
- **접두사가 없으면 전환 자체가 불가능하다**: 어떤 알고리즘으로 만들어진 값인지 알 수 없어 검증조차 못 한다. `DelegatingPasswordEncoder`를 쓰는 진짜 이유가 여기에 있다.

이 실습은 처음부터 Argon2id로 시작하므로 실제 마이그레이션 코드는 작성하지 않는다.

## 7. DelegatingPasswordEncoder가 하는 일

`DelegatingPasswordEncoder`는 저장된 해시 문자열 앞에 `{argon2}`, `{bcrypt}`, `{scrypt}` 같은 접두사를 붙여서 어떤 알고리즘으로 인코딩했는지 함께 기록한다. 이 설정에서 새로 저장되는 값의 접두사는 `{argon2}`다.

- `encode(rawPassword)`: `ENCODING_ID`가 가리키는 인코더로 해시한 뒤 접두사를 붙여 반환한다. 회원가입, 비밀번호 변경 시 우리 코드(`UserAccountService`)가 직접 호출한다.
- `matches(rawPassword, encodedPassword)`: 접두사를 읽어 맵에서 해당 인코더를 찾아 비교한다. 로그인 시에는 우리가 직접 호출하지 않고, `DaoAuthenticationProvider`가 내부적으로 호출한다.
- `upgradeEncoding(encodedPassword)`: 저장된 해시의 접두사가 `ENCODING_ID`와 다르면 `true`를 반환한다. 6절의 점진적 전환이 이 메서드 위에서 이뤄진다.

## 8. 비밀번호를 다룰 때 지킬 것

- 원문 비밀번호를 로그로 남기지 않는다. `log.info(password)` 같은 코드를 절대 넣지 않는다.
- 엔티티의 `toString()`(Lombok `@ToString` 포함)에 `password` 필드를 포함하지 않는다.
- 응답으로 내려가는 DTO에는 `password` 필드 자체를 두지 않는다.

## 동작 확인
- `./gradlew bootRun`으로 앱을 정상 기동시킨다. 이 단계는 화면 변화가 없으므로, 콘솔에 에러 없이 기동 로그가 찍히는지만 확인한다.
- `PasswordEncoder` 빈 등록 외에 아직 로그인 방식은 바뀌지 않았으므로, `application.yaml`의 임시 계정으로 여전히 로그인된다.
- BouncyCastle 의존성을 빠뜨렸다면 `Argon2PasswordEncoder` 생성 시점에 `NoClassDefFoundError`가 나며 기동이 실패한다. 기동 로그에 에러가 없으면 의존성이 정상 반영된 것이다.

## 정리
- 비밀번호는 복호화 가능한 암호화가 아니라 단방향 해시로 저장한다.
- salt는 레인보우 테이블 공격을 무력화하고, work factor는 대입 공격 비용을 키운다.
- bcrypt/scrypt/Argon2id는 모두 "의도적으로 느리게" 설계된 비밀번호 전용 해시 알고리즘이다.
- `DelegatingPasswordEncoder`는 접두사로 알고리즘을 기록해, 한 컬럼에 여러 알고리즘의 해시가 섞여 있어도 각각 알맞게 검증한다.
- scrypt·Argon2는 BouncyCastle(`bcprov-jdk18on`) 의존성이 있어야 동작하며, 이 실습은 Argon2id를 기본 인코딩 알고리즘으로 쓴다.
- 알고리즘 전환은 일괄 재해싱이 불가능하고, 로그인 시점에 `upgradeEncoding`으로 한 명씩 옮기는 방법뿐이다.

## 다음 단계
- [STEP 04. UserDetails로 DB 인증 연결하기](./04-userdetails.md)
