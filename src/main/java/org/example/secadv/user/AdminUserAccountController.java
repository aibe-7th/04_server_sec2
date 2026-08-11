package org.example.secadv.user;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import lombok.RequiredArgsConstructor;

@Controller
@RequiredArgsConstructor
public class AdminUserAccountController {

    private final UserAccountService userAccountService;

    @GetMapping("/admin/user-accounts")
    // [문서와 차이] STEP 05: 모델 속성명을 문서의 "users" 대신 "userAccounts"로 통일했다.
    // 템플릿이 참조하는 이름이므로 컨트롤러와 화면 어느 한쪽만 바꾸면 렌더링이 깨진다.
    public String list(Model model) {
        model.addAttribute("userAccounts", userAccountService.findAll());
        return "admin/user-accounts";
    }
}
