package org.example.secadv.board.dto;

import java.time.Instant;
import org.example.secadv.board.Board;

public record BoardResponse(
        Long id,
        String title,
        String content,
        Long authorId,
        String authorNickname,
        Instant createdAt
) {
    public static BoardResponse from(Board board) {
        return new BoardResponse(
                board.getId(),
                board.getTitle(),
                board.getContent(),
                board.getAuthor().getId(),
                board.getAuthor().getNickname(),
                board.getCreatedAt()
        );
    }
}
