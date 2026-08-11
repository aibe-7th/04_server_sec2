package org.example.secadv.user;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;

@Controller
public class ErrorPageController {

    // [문서와 차이] STEP 07: 문서는 @GetMapping("/error/403")이지만 @RequestMapping으로 바꿨다.
    // accessDeniedPage(...)는 리다이렉트가 아니라 원본 요청을 그대로 FORWARD한다.
    // 따라서 POST /boards/{id}/delete가 거부되면 POST 그대로 /error/403에 도달하는데,
    // GET 전용 핸들러라면 405 Method Not Allowed가 나면서 403 화면이 보이지 않는다.
    // @ResponseStatus는 forward 과정에서 상태 코드가 덮이지 않도록 403을 명시적으로 고정한다.
    @ResponseStatus(HttpStatus.FORBIDDEN)
    @RequestMapping("/error/403")
    public String forbidden() {
        return "error/403";
    }
}
