package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.model.FinActionReceipt;
import iuh.fit.conversationservice.model.FinActionReceiptId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface FinActionReceiptRepository extends JpaRepository<FinActionReceipt, FinActionReceiptId> {
}

