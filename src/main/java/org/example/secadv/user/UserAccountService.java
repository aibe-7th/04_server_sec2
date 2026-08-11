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
    // [문서와 차이] STEP 05: 문서는 signup이 UserAccountResponse를 반환하지만 void로 바꿨다.
    // 가입 직후에는 redirect:/login으로 넘어갈 뿐 반환값을 쓰는 곳이 없다.
    public void signup(SignupRequest request) {
        if (userAccountRepository.existsByUsername(request.username())) {
            throw new DuplicateUsernameException(request.username());
        }
        String encodedPassword = passwordEncoder.encode(request.password());
        UserAccount account = UserAccount.register(request.username(), encodedPassword, request.nickname());
        userAccountRepository.save(account);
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
