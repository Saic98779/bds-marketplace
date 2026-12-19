package com.sidbi.bds.procurement.domain;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

@Document(collection = "rfq_invited_sellers")
@CompoundIndexes({
    @CompoundIndex(name = "uk_rfq_invite", def = "{'rfqId': 1, 'sellerId': 1}", unique = true),
    @CompoundIndex(name = "ix_invite_seller_status", def = "{'sellerId': 1, 'status': 1}"),
    @CompoundIndex(name = "ix_invite_seller_invited", def = "{'sellerId': 1, 'invitedAt': 1}")
})
@Getter
@Setter
public class RfqInvitation {

    @Id
    private String id;

    @Indexed
    private String rfqId;

    @Indexed
    private String sellerId;

    private String sellerName;

    private String invitedBy;

    private ProcEnums.InvitationStatus status = ProcEnums.InvitationStatus.INVITED;

    private LocalDateTime invitedAt = LocalDateTime.now();

    private LocalDateTime viewedAt;

    private LocalDateTime respondedAt;

    private String declineReason;

    private boolean reminderSent;
}
