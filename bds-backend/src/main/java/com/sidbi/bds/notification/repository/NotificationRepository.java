package com.sidbi.bds.notification.repository;

import com.sidbi.bds.notification.domain.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface NotificationRepository extends MongoRepository<Notification, String> {

    Page<Notification> findByRecipientId(String recipientId, Pageable pageable);

    Page<Notification> findByRecipientIdAndReadAtIsNull(String recipientId, Pageable pageable);

    Page<Notification> findByRecipientIdAndCategory(String recipientId, String category, Pageable pageable);

    long countByRecipientIdAndReadAtIsNull(String recipientId);

    Optional<Notification> findByIdAndRecipientId(String id, String recipientId);
    // markAllRead() and countByEmailStatus() are via MongoTemplate in NotificationService
}
