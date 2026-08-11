package org.example.secadv.board;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.secadv.board.dto.BoardForm;
import org.example.secadv.user.CustomUserDetails;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

@Controller
@RequestMapping("/boards")
@RequiredArgsConstructor
public class BoardController {

    private final BoardService boardService;

    @GetMapping
    public String list(@AuthenticationPrincipal CustomUserDetails user, Model model) {
        model.addAttribute("boards", boardService.findAll());
        model.addAttribute("isLoggedIn", user != null);
        return "boards/list";
    }

    @GetMapping("/new")
    public String newForm(Model model) {
        model.addAttribute("boardForm", new BoardForm());
        return "boards/form";
    }

    // [문서와 차이] STEP 08: BoardService.create가 void를 반환하므로(생성된 id를 알 수 없어),
    // 생성된 게시글의 상세 페이지로 리다이렉트할 수 없어 목록 페이지("/boards")로 리다이렉트한다.
    @PostMapping
    public String create(
            @Valid @ModelAttribute("boardForm") BoardForm form,
            BindingResult bindingResult,
            @AuthenticationPrincipal CustomUserDetails user,
            Model model
    ) {
        if (bindingResult.hasErrors()) {
            return "boards/form";
        }
        boardService.create(form.getTitle(), form.getContent(), user.getId());
        return "redirect:/boards";
    }

    @GetMapping("/{id}")
    public String detail(
            @PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails user,
            Model model
    ) {
        var board = boardService.findById(id);
        model.addAttribute("board", board);
        model.addAttribute("isLoggedIn", user != null);
        model.addAttribute("canEdit", user != null && board.authorId().equals(user.getId()));
        return "boards/detail";
    }

    @GetMapping("/{id}/edit")
    public String editForm(
            @PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails user,
            Model model
    ) {
        var board = boardService.findById(id);
        var form = new BoardForm();
        form.setTitle(board.title());
        form.setContent(board.content());
        model.addAttribute("boardForm", form);
        model.addAttribute("boardId", id);
        return "boards/form";
    }

    @PostMapping("/{id}/edit")
    public String edit(
            @PathVariable Long id,
            @Valid @ModelAttribute("boardForm") BoardForm form,
            BindingResult bindingResult,
            @AuthenticationPrincipal CustomUserDetails user,
            Model model
    ) {
        if (bindingResult.hasErrors()) {
            model.addAttribute("boardId", id);
            return "boards/form";
        }
        boardService.update(id, user.getId(), form.getTitle(), form.getContent());
        return "redirect:/boards/" + id;
    }

    @PostMapping("/{id}/delete")
    public String delete(
            @PathVariable Long id,
            @AuthenticationPrincipal CustomUserDetails user
    ) {
        boardService.delete(id, user.getId());
        return "redirect:/boards";
    }
}
