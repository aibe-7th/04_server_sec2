package org.example.secadv.common;

import java.util.NoSuchElementException;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.servlet.ModelAndView;

// 주의: AccessDeniedException은 여기서 절대 가로채지 않는다. @ControllerAdvice는 MVC(디스패처 서블릿)
// 레벨에서 예외를 가로채므로, 여기서 AccessDeniedException을 잡으면 스프링 시큐리티의
// ExceptionTranslationFilter(필터 체인)까지 도달하지 못해 SecurityConfig의 accessDeniedPage("/error/403")
// 흐름이 무력화된다. 시큐리티와 무관한 NoSuchElementException만 여기서 처리한다.
@ControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(NoSuchElementException.class)
    public ModelAndView handleNotFound(NoSuchElementException e) {
        ModelAndView mav = new ModelAndView("error/404");
        mav.setStatus(HttpStatus.NOT_FOUND);
        return mav;
    }
}
