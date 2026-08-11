package org.example.secadv.config;

import java.util.EnumSet;
import java.util.UUID;

import org.example.secadv.user.AuthProvider;
import org.example.secadv.user.Role;
import org.example.secadv.user.UserAccount;
import org.example.secadv.user.UserAccountRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class InitialDataLoader implements CommandLineRunner {

    private final UserAccountRepository userAccountRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) {
        if (userAccountRepository.existsByUsername("admin")) {
            return;
        }
        // [문서와 차이] STEP 04: 문서는 UserAccount.register(...)로 만든 뒤
        // admin.getRoles().addAll(Set.of(Role.ADMIN, Role.USER))로 ADMIN을 추가하지만,
        // STEP 02에서 getRoles()가 Collections.unmodifiableSet(...)을 반환하도록 설계했기 때문에
        // 그 방식은 UnsupportedOperationException으로 실패한다. register(...)는 항상 USER만 부여하며,
        // 이는 "가입 경로로는 ADMIN을 얻을 수 없다"는 STEP 11의 원칙이기도 하므로 그대로 둔다.
        // 대신 시딩 전용인 이곳에서만 @Builder로 roles를 직접 지정해 ADMIN 계정을 만든다.
        UserAccount admin = UserAccount.builder()
                .uuid(UUID.randomUUID())
                .username("admin")
                .password(passwordEncoder.encode("admin1234"))
                .nickname("관리자")
                .enabled(true)
                .provider(AuthProvider.LOCAL)
                .roles(EnumSet.of(Role.ADMIN, Role.USER))
                .build();
        userAccountRepository.save(admin);
    }
}
