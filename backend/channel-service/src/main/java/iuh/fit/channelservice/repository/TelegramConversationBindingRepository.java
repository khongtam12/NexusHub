package iuh.fit.channelservice.repository;

import iuh.fit.channelservice.model.TelegramConversationBinding;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Repository
public interface TelegramConversationBindingRepository extends JpaRepository<TelegramConversationBinding, String> {

    @Modifying
    @Transactional
    @Query(value = """
            INSERT INTO telegram_conversation_bindings
                (conversation_id, channel_id, chat_id, telegram_user_id, updated_at)
            VALUES (:conversationId, :channelId, :chatId, :telegramUserId, now())
            ON CONFLICT (conversation_id) DO UPDATE
            SET channel_id = EXCLUDED.channel_id,
                chat_id = EXCLUDED.chat_id,
                telegram_user_id = EXCLUDED.telegram_user_id,
                updated_at = EXCLUDED.updated_at
            """, nativeQuery = true)
    int upsert(@Param("conversationId") String conversationId,
            @Param("channelId") String channelId,
            @Param("chatId") String chatId,
            @Param("telegramUserId") String telegramUserId);

    @Query("SELECT b FROM TelegramConversationBinding b JOIN FETCH b.channel WHERE b.conversationId = :conversationId")
    Optional<TelegramConversationBinding> findWithChannel(@Param("conversationId") String conversationId);
}
