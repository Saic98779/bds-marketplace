package com.sidbi.bds.common.client.dto;

public record AuditEvent(
        String service,
        String actorId,
        String actorRole,
        String actorName,
        String action,
        String entityType,
        String entityId,
        String details,
        String ipAddress
) {
}
