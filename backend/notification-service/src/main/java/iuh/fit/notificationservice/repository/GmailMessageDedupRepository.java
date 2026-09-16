package iuh.fit.notificationservice.repository;

import iuh.fit.notificationservice.model.GmailMessageDedup;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface GmailMessageDedupRepository extends MongoRepository<GmailMessageDedup, String> {
}
