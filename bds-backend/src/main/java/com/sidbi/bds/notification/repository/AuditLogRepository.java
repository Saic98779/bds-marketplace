package com.sidbi.bds.notification.repository;

import com.sidbi.bds.notification.domain.AuditLog;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface AuditLogRepository extends MongoRepository<AuditLog, String> {
}
