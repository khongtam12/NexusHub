package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.model.ConversationMetrics;
import iuh.fit.conversationservice.model.StateTrigger;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;

public interface ConversationMetricsRepository extends JpaRepository<ConversationMetrics, String> {

        @Modifying
        @Query("UPDATE ConversationMetrics m SET m.firstHandoffAt = :at, m.firstHandoffTrigger = :trigger " +
                        "WHERE m.conversationId = :id AND m.firstHandoffAt IS NULL")
        int markFirstHandoff(@Param("id") String conversationId, @Param("at") LocalDateTime at,
                        @Param("trigger") StateTrigger trigger);

        @Modifying
        @Query("UPDATE ConversationMetrics m SET m.firstAssignedAt = :at " +
                        "WHERE m.conversationId = :id AND m.firstAssignedAt IS NULL")
        int markFirstAssigned(@Param("id") String conversationId, @Param("at") LocalDateTime at);

        @Modifying
        @Query("UPDATE ConversationMetrics m SET m.firstResolvedAt = :at " +
                        "WHERE m.conversationId = :id AND m.firstResolvedAt IS NULL")
        int markFirstResolved(@Param("id") String conversationId, @Param("at") LocalDateTime at);

        @Modifying
        @Query("UPDATE ConversationMetrics m SET " +
                        "m.firstAgentReplyAt = CASE WHEN m.firstHandoffAt IS NOT NULL AND m.firstHandoffAt > :at " +
                        "THEN m.firstHandoffAt ELSE :at END, " +
                        "m.firstAgentReplyBy = :agentId " +
                        "WHERE m.conversationId = :id AND m.firstAgentReplyAt IS NULL")
        int markFirstAgentReply(@Param("id") String conversationId, @Param("at") LocalDateTime at,
                        @Param("agentId") String agentId);

        @Modifying
        @Query("UPDATE ConversationMetrics m SET m.reopenCount = m.reopenCount + 1 WHERE m.conversationId = :id")
        int incrementReopen(@Param("id") String conversationId);

        @Modifying
        @Query("UPDATE ConversationMetrics m SET m.transferCount = m.transferCount + 1 WHERE m.conversationId = :id")
        int incrementTransfer(@Param("id") String conversationId);

        @Modifying
        @Query("UPDATE ConversationMetrics m SET m.inboundMessageCount = m.inboundMessageCount + 1 " +
                        "WHERE m.conversationId = :id")
        int incrementInboundMessages(@Param("id") String conversationId);

        @Modifying
        @Query("UPDATE ConversationMetrics m SET m.agentMessageCount = m.agentMessageCount + 1 " +
                        "WHERE m.conversationId = :id")
        int incrementAgentMessages(@Param("id") String conversationId);

        @Modifying
        @Query("UPDATE ConversationMetrics m SET m.botMessageCount = m.botMessageCount + 1 " +
                        "WHERE m.conversationId = :id")
        int incrementBotMessages(@Param("id") String conversationId);
}
