package iuh.fit.channelservice.repository;

import iuh.fit.channelservice.model.ChannelConversationBinding;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Repository
public interface ChannelConversationBindingRepository extends JpaRepository<ChannelConversationBinding, String> {

    /** Không đụng tới metadata: đó là phần riêng của từng kênh, upsert định tuyến không được xoá nó. */
    @Modifying
    @Transactional
    @Query(value = """
            INSERT INTO channel_conversation_bindings
                (conversation_id, channel_id, external_chat_id, external_user_id, updated_at)
            VALUES (:conversationId, :channelId, :externalChatId, :externalUserId, now())
            ON CONFLICT (conversation_id) DO UPDATE
            SET channel_id = EXCLUDED.channel_id,
                external_chat_id = EXCLUDED.external_chat_id,
                external_user_id = EXCLUDED.external_user_id,
                updated_at = EXCLUDED.updated_at
            """, nativeQuery = true)
    int upsert(@Param("conversationId") String conversationId,
            @Param("channelId") String channelId,
            @Param("externalChatId") String externalChatId,
            @Param("externalUserId") String externalUserId);

    @Query("SELECT b FROM ChannelConversationBinding b JOIN FETCH b.channel WHERE b.conversationId = :conversationId")
    Optional<ChannelConversationBinding> findWithChannel(@Param("conversationId") String conversationId);
}
