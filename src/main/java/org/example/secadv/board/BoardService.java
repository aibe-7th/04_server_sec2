package org.example.secadv.board;

import java.util.List;
import java.util.NoSuchElementException;
import lombok.RequiredArgsConstructor;
import org.example.secadv.board.dto.BoardResponse;
import org.example.secadv.user.UserAccountRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class BoardService {

    private final BoardRepository boardRepository;
    private final UserAccountRepository userAccountRepository;

    @Transactional(readOnly = true)
    public List<BoardResponse> findAll() {
        return boardRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(BoardResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public BoardResponse findById(Long id) {
        Board board = boardRepository.findWithAuthorById(id)
                .orElseThrow(() -> new NoSuchElementException("게시글이 존재하지 않습니다: " + id));
        return BoardResponse.from(board);
    }

    // [문서와 차이] STEP 08: 문서는 create가 Long(생성된 게시글 id)을 반환하지만 void로 바꿨다.
    // 이로 인해 BoardController.create()는 생성 직후 상세 페이지가 아니라 목록 페이지로 리다이렉트한다.
    @Transactional
    public void create(String title, String content, Long authorId) {
        var author = userAccountRepository.getReferenceById(authorId);
        Board board = Board.write(title, content, author);
        boardRepository.save(board);
    }

    @Transactional
    public void update(Long boardId, Long userAccountId, String title, String content) {
        Board board = boardRepository.findById(boardId)
                .orElseThrow(() -> new NoSuchElementException("게시글이 존재하지 않습니다: " + boardId));

        if (!board.isAuthor(userAccountId)) {
            throw new AccessDeniedException("작성자만 수정 가능");
        }

        board.update(title, content);
        // 트랜잭션 안에서 필드를 바꾸면 Dirty Checking으로 커밋 시점에 자동 UPDATE되므로 save() 호출이 필요 없다.
    }

    @Transactional
    public void delete(Long boardId, Long userAccountId) {
        Board board = boardRepository.findById(boardId)
                .orElseThrow(() -> new NoSuchElementException("게시글이 존재하지 않습니다: " + boardId));

        if (!board.isAuthor(userAccountId)) {
            throw new AccessDeniedException("작성자만 삭제 가능");
        }

        boardRepository.delete(board);
    }
}
