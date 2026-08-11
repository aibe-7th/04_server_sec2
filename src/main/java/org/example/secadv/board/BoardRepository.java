package org.example.secadv.board;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BoardRepository extends JpaRepository<Board, Long> {

    @EntityGraph(attributePaths = "author")
    List<Board> findAllByOrderByCreatedAtDesc();

    @Query("select b from Board b join fetch b.author where b.id = :id")
    Optional<Board> findWithAuthorById(@Param("id") Long id);
}
