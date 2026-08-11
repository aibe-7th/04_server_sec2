package org.example.secadv.user;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.example.secadv.common.DuplicateUsernameException;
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
        // [문서와 차이] STEP 05: 문서는 DuplicateUsernameException을 그대로 던지고 끝나는데,
        // 그러면 이미 쓰이는 아이디를 입력한 사용자에게 500 에러 페이지가 보인다.
        // 중복 아이디는 서버 장애가 아니라 정상적인 입력 오류이므로 폼 오류로 되돌린다.
        try {
            userAccountService.signup(request);
        } catch (DuplicateUsernameException e) {
            bindingResult.rejectValue("username", "duplicate", "이미 사용 중인 아이디입니다.");
            return "signup";
        }
        return "redirect:/login?signup";
    }

    // [문서와 차이] STEP 05: loginPage("/login") 커스텀 로그인 화면 렌더링을 위해 GET /login 매핑 추가
    @GetMapping("/login")
    public String loginForm() {
        return "login";
    }

    // @AuthenticationPrincipal로 로그인 회원 정보를 꺼내는 방법은 STEP 06에서 자세히 다룬다.
    // [문서와 차이] STEP 05: 모델 속성명을 문서의 "me" 대신 "userAccount"로 통일했다.
    // "me"는 무엇이 담겼는지 드러나지 않아 타입명을 따르는 쪽으로 맞췄다.
    @GetMapping("/user-accounts/me")
    public String myInfo(@AuthenticationPrincipal CustomUserDetails principal, Model model) {
        UserAccountResponse response = userAccountService.getMyInfo(principal.getId());
        model.addAttribute("userAccount", response);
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
            model.addAttribute("userAccount", userAccountService.getMyInfo(principal.getId()));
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
            model.addAttribute("userAccount", userAccountService.getMyInfo(principal.getId()));
            model.addAttribute("nicknameUpdateRequest", new NicknameUpdateRequest(""));
            return "user-accounts/me";
        }
        // [문서와 차이] STEP 05: 현재 비밀번호가 틀리면 서비스가 IllegalArgumentException을 던지는데,
        // 문서에는 이를 받는 코드가 없어 사용자에게 500 에러 페이지가 보인다.
        // 비밀번호 오입력은 정상적인 입력 오류이므로 해당 필드 오류로 되돌린다.
        try {
            userAccountService.changePassword(principal.getId(), request.currentPassword(), request.newPassword());
        } catch (IllegalArgumentException e) {
            bindingResult.rejectValue("currentPassword", "mismatch", e.getMessage());
            model.addAttribute("userAccount", userAccountService.getMyInfo(principal.getId()));
            model.addAttribute("nicknameUpdateRequest", new NicknameUpdateRequest(""));
            return "user-accounts/me";
        }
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
