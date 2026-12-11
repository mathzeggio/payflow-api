package io.github.mathzeggio.payflow.outbox;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {

    /**
     * Oldest unpublished events first. In a multi-instance deployment this
     * would add {@code FOR UPDATE SKIP LOCKED} so relays don't fight over
     * the same rows; the single-instance version keeps it simple and relies
     * on consumer idempotency for the at-least-once guarantee.
     */
    @Query("select e from OutboxEvent e where e.publishedAt is null order by e.createdAt asc")
    List<OutboxEvent> findUnpublished(org.springframework.data.domain.Pageable pageable);
}
