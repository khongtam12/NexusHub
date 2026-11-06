package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.model.ConversationSlaTarget;
import iuh.fit.conversationservice.model.SlaTargetStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface ConversationSlaTargetRepository extends JpaRepository<ConversationSlaTarget, String> {

    List<ConversationSlaTarget> findByConversationIdOrderByStartedAtAsc(String conversationId);

    /** Mục tiêu đang chạy đã quá hạn, cũ nhất trước (job đánh dấu trễ hạn xử lý theo lô). */
    List<ConversationSlaTarget> findTop500ByStatusAndDueAtLessThanEqualOrderByDueAtAsc(SlaTargetStatus status,
                                                                                    Instant now);
}
