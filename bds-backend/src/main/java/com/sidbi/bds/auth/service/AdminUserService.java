package com.sidbi.bds.auth.service;

import com.sidbi.bds.auth.config.AuthProperties;
import com.sidbi.bds.auth.domain.Enums;
import com.sidbi.bds.auth.domain.PurchaserProfile;
import com.sidbi.bds.auth.domain.SellerDocument;
import com.sidbi.bds.auth.domain.SellerProfile;
import com.sidbi.bds.auth.domain.User;
import com.sidbi.bds.auth.dto.AdminDtos;
import com.sidbi.bds.auth.dto.BuyerDtos;
import com.sidbi.bds.auth.dto.SellerDtos;
import com.sidbi.bds.auth.repository.PurchaserProfileRepository;
import com.sidbi.bds.auth.repository.RefreshTokenRepository;
import com.sidbi.bds.auth.repository.SellerProfileRepository;
import com.sidbi.bds.auth.repository.UserRepository;
import com.sidbi.bds.auth.repository.VerificationRecordRepository;
import com.sidbi.bds.common.api.PageRequestFactory;
import com.sidbi.bds.common.api.PageResponse;
import com.sidbi.bds.common.client.NotificationClient;
import com.sidbi.bds.common.crypto.FieldCrypto;
import com.sidbi.bds.common.crypto.Masking;
import com.sidbi.bds.common.exception.BusinessException;
import com.sidbi.bds.common.security.AuthUser;
import com.sidbi.bds.common.security.CurrentUser;
import com.sidbi.bds.common.security.Permission;
import com.sidbi.bds.common.security.Role;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AdminUserService {

    private final UserRepository userRepository;
    private final SellerProfileRepository sellerProfileRepository;
    private final PurchaserProfileRepository purchaserProfileRepository;
    private final VerificationRecordRepository verificationRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final SellerDocumentService documentService;
    private final RegistrationService registrationService;
    private final AuthService authService;
    private final SellerSyncService sellerSyncService;
    private final NotificationClient notificationClient;
    private final AuthProperties properties;
    private final FieldCrypto crypto;
    private final UserMapper mapper;
    private final MongoTemplate mongoTemplate;

    public record UserFilter(Role role, Enums.UserStatus status, String q, String state) {
    }

    @Transactional(readOnly = true)
    public PageResponse<AdminDtos.AdminUserRow> list(UserFilter filter, int page, int size) {
        if (filter.role() == Role.SELLER) {
            CurrentUser.require(Permission.SELLER_VERIFY);
        } else if (filter.role() == Role.BUYER) {
            CurrentUser.require(Permission.BUYER_MANAGE);
        } else if (filter.role() == Role.ADMIN) {
            CurrentUser.require(Permission.USER_ADMIN);
        }
        var pageable = PageRequestFactory.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        List<Criteria> parts = buildUserCriteria(filter);
        Criteria criteria = parts.isEmpty() ? new Criteria() : new Criteria().andOperator(parts);
        Query query = new Query(criteria);
        long total = mongoTemplate.count(query, User.class);
        List<User> content = mongoTemplate.find(query.with(pageable), User.class);
        Page<User> users = new PageImpl<>(content, pageable, total);
        List<String> ids = content.stream().map(User::getId).toList();
        Map<String, SellerProfile> sellers = sellerProfileRepository.findByUserIdIn(ids).stream()
                .collect(Collectors.toMap(SellerProfile::getUserId, Function.identity()));
        Map<String, PurchaserProfile> buyers = purchaserProfileRepository.findByUserIdIn(ids).stream()
                .collect(Collectors.toMap(PurchaserProfile::getUserId, Function.identity()));
        return PageResponse.of(users, u -> row(u, sellers.get(u.getId()), buyers.get(u.getId())));
    }

    @Transactional(readOnly = true)
    public AdminDtos.AdminUserDetail detail(String userId) {
        notificationClient.audit("ADMIN_VIEWED_USER", "USER", userId, null);
        return buildDetail(userId);
    }

    private AdminDtos.AdminUserDetail buildDetail(String userId) {
        User user = user(userId);
        requireFor(user.getRole());
        SellerDtos.SellerProfileResponse seller = null;
        BuyerDtos.BuyerProfileResponse buyer = null;
        List<SellerDtos.DocumentResponse> documents = List.of();
        List<SellerDtos.RequiredDocument> checklist = List.of();
        if (user.getRole() == Role.SELLER) {
            SellerProfile profile = sellerProfileRepository.findByUserId(userId).orElseThrow();
            List<SellerDocument> docs = documentService.list(userId);
            seller = mapper.seller(profile, true);
            documents = docs.stream().map(mapper::document).toList();
            checklist = mapper.checklist(profile, docs);
        } else if (user.getRole() == Role.BUYER) {
            buyer = purchaserProfileRepository.findByUserId(userId).map(p -> mapper.buyer(p, true)).orElse(null);
        }
        return new AdminDtos.AdminUserDetail(user.getId(), user.getReferenceNo(), user.getFullName(), user.getEmail(), user.getMobile(),
                user.getRole(), user.getStatus(), user.getStatusRemarks(), user.getDesignation(), mapper.permissionCodes(user),
                user.isEmailVerified(), user.isLocked(), user.getCreatedAt(), user.getLastLoginAt(), seller, buyer, documents, checklist,
                verificationRepository.findByUserIdOrderByCreatedAtDesc(userId).stream().map(mapper::history).toList());
    }

    @Transactional
    public AdminDtos.AdminUserDetail approve(String userId, AdminDtos.AdminActionRequest request) {
        User user = user(userId);
        requireFor(user.getRole());
        if (user.getStatus() != Enums.UserStatus.PENDING_VERIFICATION && user.getStatus() != Enums.UserStatus.INFO_REQUESTED) {
            throw BusinessException.conflict("Only pending applications can be approved");
        }
        if (user.getRole() == Role.SELLER && user.getCreatedByAdmin() == null) {
            SellerProfile profile = sellerProfileRepository.findByUserId(userId).orElseThrow();
            List<SellerDocument> docs = documentService.list(userId);
            List<String> missing = mapper.checklist(profile, docs).stream()
                    .filter(c -> c.mandatory() && !c.uploaded())
                    .map(c -> c.documentType().name())
                    .toList();
            if (!missing.isEmpty()) {
                throw BusinessException.unprocessable("Mandatory documents missing: " + String.join(", ", missing)
                        + ". Request additional information from the applicant.");
            }
        }
        AuthUser admin = CurrentUser.get();
        Enums.UserStatus previous = user.getStatus();
        user.setStatus(Enums.UserStatus.ACTIVE);
        user.setStatusRemarks(request.remarks());
        user.setStatusChangedAt(LocalDateTime.now());
        user.setPermissions(resolvePermissions(user.getRole(), request.permissions()));
        userRepository.save(user);
        if (user.getRole() == Role.SELLER) {
            SellerProfile profile = sellerProfileRepository.findByUserId(userId).orElseThrow();
            profile.setVerifiedAt(LocalDateTime.now());
            profile.setVerifiedBy(admin.userId());
            profile.setReverificationDue(LocalDate.now().plusMonths(properties.getReverificationMonths()));
            sellerProfileRepository.save(profile);
        }
        registrationService.record(userId, Enums.VerificationAction.APPROVE, previous, Enums.UserStatus.ACTIVE, request.remarks(), admin.userId(), admin.name());
        sellerSyncService.sync(user);
        notificationClient.notify(userId, "ACCOUNT_APPROVED", "VERIFICATION", dashboardFor(user.getRole()),
                Map.of("name", user.getFullName(), "reference", user.getReferenceNo(), "remarks", nz(request.remarks())));
        notificationClient.audit("USER_APPROVED", "USER", userId, request.remarks());
        return buildDetail(userId);
    }

    @Transactional
    public AdminDtos.AdminUserDetail reject(String userId, String remarks) {
        User user = user(userId);
        requireFor(user.getRole());
        if (user.getStatus() != Enums.UserStatus.PENDING_VERIFICATION && user.getStatus() != Enums.UserStatus.INFO_REQUESTED) {
            throw BusinessException.conflict("Only pending applications can be rejected");
        }
        transition(user, Enums.UserStatus.REJECTED, Enums.VerificationAction.REJECT, remarks);
        user.setPermissions(EnumSet.noneOf(Permission.class));
        userRepository.save(user);
        refreshTokenRepository.deleteByUserId(userId);
        notificationClient.notify(userId, "ACCOUNT_REJECTED", "VERIFICATION", null,
                Map.of("name", user.getFullName(), "reference", user.getReferenceNo(), "remarks", nz(remarks)));
        notificationClient.audit("USER_REJECTED", "USER", userId, remarks);
        return buildDetail(userId);
    }

    @Transactional
    public AdminDtos.AdminUserDetail requestInfo(String userId, String remarks) {
        User user = user(userId);
        requireFor(user.getRole());
        if (user.getStatus() != Enums.UserStatus.PENDING_VERIFICATION) {
            throw BusinessException.conflict("Additional information can be requested only for pending applications");
        }
        transition(user, Enums.UserStatus.INFO_REQUESTED, Enums.VerificationAction.REQUEST_INFO, remarks);
        notificationClient.notify(userId, "ACCOUNT_INFO_REQUESTED", "VERIFICATION", user.getRole() == Role.SELLER ? "/seller/profile" : "/buyer/profile",
                Map.of("name", user.getFullName(), "reference", user.getReferenceNo(), "remarks", nz(remarks)));
        notificationClient.audit("USER_INFO_REQUESTED", "USER", userId, remarks);
        return buildDetail(userId);
    }

    @Transactional
    public AdminDtos.AdminUserDetail suspend(String userId, String remarks) {
        User user = user(userId);
        requireFor(user.getRole());
        if (user.getId().equals(CurrentUser.id())) {
            throw BusinessException.conflict("You cannot suspend your own account");
        }
        if (user.getStatus() != Enums.UserStatus.ACTIVE) {
            throw BusinessException.conflict("Only active accounts can be suspended");
        }
        transition(user, Enums.UserStatus.SUSPENDED, Enums.VerificationAction.SUSPEND, remarks);
        refreshTokenRepository.deleteByUserId(userId);
        sellerSyncService.sync(user);
        notificationClient.notify(userId, "ACCOUNT_SUSPENDED", "VERIFICATION", null,
                Map.of("name", user.getFullName(), "reference", user.getReferenceNo(), "remarks", nz(remarks)));
        notificationClient.audit("USER_SUSPENDED", "USER", userId, remarks);
        return buildDetail(userId);
    }

    @Transactional
    public AdminDtos.AdminUserDetail activate(String userId, String remarks) {
        User user = user(userId);
        requireFor(user.getRole());
        if (user.getStatus() != Enums.UserStatus.SUSPENDED && user.getStatus() != Enums.UserStatus.DEACTIVATED
                && user.getStatus() != Enums.UserStatus.REJECTED) {
            throw BusinessException.conflict("Only suspended, deactivated or rejected accounts can be activated");
        }
        transition(user, Enums.UserStatus.ACTIVE, Enums.VerificationAction.REACTIVATE, remarks);
        if (user.getPermissions().isEmpty()) {
            user.setPermissions(EnumSet.copyOf(Permission.defaultsFor(user.getRole())));
            userRepository.save(user);
        }
        if (user.getRole() == Role.SELLER) {
            sellerProfileRepository.findByUserId(userId).ifPresent(p -> {
                if (p.getVerifiedAt() == null) {
                    p.setVerifiedAt(LocalDateTime.now());
                    p.setVerifiedBy(CurrentUser.id());
                }
                p.setReverificationDue(LocalDate.now().plusMonths(properties.getReverificationMonths()));
                sellerProfileRepository.save(p);
            });
        }
        sellerSyncService.sync(user);
        notificationClient.notify(userId, "ACCOUNT_REACTIVATED", "VERIFICATION", dashboardFor(user.getRole()),
                Map.of("name", user.getFullName(), "reference", user.getReferenceNo(), "remarks", nz(remarks)));
        notificationClient.audit("USER_ACTIVATED", "USER", userId, remarks);
        return buildDetail(userId);
    }

    @Transactional
    public AdminDtos.AdminUserDetail updatePermissions(String userId, Set<Permission> permissions) {
        CurrentUser.require(Permission.USER_ADMIN);
        User user = user(userId);
        if (user.getId().equals(CurrentUser.id()) && !permissions.contains(Permission.USER_ADMIN)) {
            throw BusinessException.conflict("You cannot remove your own user administration privilege");
        }
        Set<Permission> filtered = EnumSet.noneOf(Permission.class);
        permissions.stream().filter(p -> p.getRole() == user.getRole()).forEach(filtered::add);
        user.setPermissions(filtered);
        userRepository.save(user);
        AuthUser admin = CurrentUser.get();
        registrationService.record(userId, Enums.VerificationAction.PRIVILEGES_UPDATED, user.getStatus(), user.getStatus(),
                filtered.stream().map(Enum::name).collect(Collectors.joining(", ")), admin.userId(), admin.name());
        sellerSyncService.sync(user);
        notificationClient.notify(userId, "PRIVILEGES_UPDATED", "VERIFICATION", null,
                Map.of("name", user.getFullName(), "privileges", filtered.isEmpty() ? "None" :
                        filtered.stream().map(Permission::getDescription).collect(Collectors.joining(", "))));
        notificationClient.audit("PRIVILEGES_UPDATED", "USER", userId, filtered.toString());
        return buildDetail(userId);
    }

    @Transactional
    public AdminDtos.CreatedUserResponse resetPassword(String userId) {
        User user = user(userId);
        requireFor(user.getRole());
        String temporary = PasswordPolicy.generate();
        authService.applyPassword(user, temporary);
        user.setMustChangePassword(true);
        user.setLockedUntil(null);
        user.setFailedAttempts(0);
        userRepository.save(user);
        refreshTokenRepository.deleteByUserId(userId);
        notificationClient.email(user.getEmail(), "BDS Marketplace password reset",
                "Your password has been reset by an administrator. Temporary password: " + temporary + ". Please change it after signing in.");
        notificationClient.audit("PASSWORD_RESET_BY_ADMIN", "USER", userId, null);
        return new AdminDtos.CreatedUserResponse(userId, user.getReferenceNo(), temporary);
    }

    @Transactional
    public void unlock(String userId) {
        User user = user(userId);
        requireFor(user.getRole());
        user.setLockedUntil(null);
        user.setFailedAttempts(0);
        userRepository.save(user);
        notificationClient.audit("USER_UNLOCKED", "USER", userId, null);
    }

    @Transactional
    public void setFeatured(String userId, boolean featured) {
        CurrentUser.require(Permission.SELLER_VERIFY);
        SellerProfile profile = sellerProfileRepository.findByUserId(userId)
                .orElseThrow(() -> BusinessException.notFound("Seller not found"));
        profile.setFeatured(featured);
        sellerProfileRepository.save(profile);
        notificationClient.audit(featured ? "SELLER_FEATURED" : "SELLER_UNFEATURED", "USER", userId, null);
    }

    @Transactional(readOnly = true)
    public ResponseEntity<Resource> downloadDocument(String userId, String documentId) {
        CurrentUser.require(Permission.SELLER_VERIFY);
        notificationClient.audit("SELLER_DOCUMENT_DOWNLOADED", "SELLER_DOCUMENT", documentId, "user " + userId);
        return documentService.download(userId, documentId);
    }

    @Transactional
    public SellerDtos.DocumentResponse verifyDocument(String userId, String documentId, AdminDtos.DocumentVerifyRequest request) {
        CurrentUser.require(Permission.SELLER_VERIFY);
        SellerDocument document = documentService.verify(userId, documentId, request.verified(), request.remarks(), CurrentUser.id());
        notificationClient.audit(request.verified() ? "DOCUMENT_VERIFIED" : "DOCUMENT_UNVERIFIED", "SELLER_DOCUMENT", documentId, request.remarks());
        return mapper.document(document);
    }

    public List<AdminDtos.PermissionInfo> permissionCatalog() {
        List<AdminDtos.PermissionInfo> list = new ArrayList<>();
        for (Permission p : Permission.values()) {
            list.add(new AdminDtos.PermissionInfo(p.name(), p.getRole(), p.getDescription()));
        }
        return list;
    }

    AdminDtos.AdminUserRow row(User u, SellerProfile seller, PurchaserProfile buyer) {
        String organisation = seller != null ? seller.getOrganisationName() : buyer != null ? buyer.getOrganisationName() : null;
        String state = seller != null ? seller.getState() : buyer != null ? buyer.getState() : null;
        String district = seller != null ? seller.getDistrict() : buyer != null ? buyer.getDistrict() : null;
        String type = seller != null ? seller.getProviderType().name() : buyer != null ? buyer.getPurchaserType().name() : u.getDesignation();
        return new AdminDtos.AdminUserRow(u.getId(), u.getReferenceNo(), u.getFullName(), organisation, Masking.email(u.getEmail()),
                Masking.mobile(u.getMobile()), u.getRole(), u.getStatus(), state, district, type, mapper.permissionCodes(u),
                u.getCreatedAt(), u.getLastLoginAt());
    }

    private void transition(User user, Enums.UserStatus to, Enums.VerificationAction action, String remarks) {
        AuthUser admin = CurrentUser.get();
        Enums.UserStatus previous = user.getStatus();
        user.setStatus(to);
        user.setStatusRemarks(remarks);
        user.setStatusChangedAt(LocalDateTime.now());
        userRepository.save(user);
        registrationService.record(user.getId(), action, previous, to, remarks, admin.userId(), admin.name());
    }

    private List<Criteria> buildUserCriteria(UserFilter filter) {
        List<Criteria> parts = new ArrayList<>();
        if (filter.role() != null) {
            parts.add(Criteria.where("role").is(filter.role()));
        }
        if (filter.status() != null) {
            parts.add(Criteria.where("status").is(filter.status()));
        }
        if (filter.state() != null && !filter.state().isBlank()) {
            List<String> sellerIds = mongoTemplate.find(
                    new Query(Criteria.where("state").is(filter.state())), SellerProfile.class)
                    .stream().map(SellerProfile::getUserId).toList();
            List<String> buyerIds = mongoTemplate.find(
                    new Query(Criteria.where("state").is(filter.state())), PurchaserProfile.class)
                    .stream().map(PurchaserProfile::getUserId).toList();
            List<String> stateUserIds = new ArrayList<>(sellerIds);
            stateUserIds.addAll(buyerIds);
            parts.add(Criteria.where("_id").in(stateUserIds));
        }
        if (filter.q() != null && !filter.q().isBlank()) {
            String q = filter.q().trim();
            String regex = ".*" + Pattern.quote(q) + ".*";
            List<String> sellerOrgIds = mongoTemplate.find(
                    new Query(Criteria.where("organisationName").regex(regex, "i")), SellerProfile.class)
                    .stream().map(SellerProfile::getUserId).toList();
            List<String> buyerOrgIds = mongoTemplate.find(
                    new Query(Criteria.where("organisationName").regex(regex, "i")), PurchaserProfile.class)
                    .stream().map(PurchaserProfile::getUserId).toList();
            List<Criteria> textOr = new ArrayList<>();
            textOr.add(Criteria.where("fullName").regex(regex, "i"));
            textOr.add(Criteria.where("referenceNo").regex(regex, "i"));
            textOr.add(Criteria.where("emailHash").is(crypto.blindIndex(q)));
            textOr.add(Criteria.where("mobileHash").is(crypto.blindIndex(q)));
            if (!sellerOrgIds.isEmpty() || !buyerOrgIds.isEmpty()) {
                List<String> orgUserIds = new ArrayList<>(sellerOrgIds);
                orgUserIds.addAll(buyerOrgIds);
                textOr.add(Criteria.where("_id").in(orgUserIds));
            }
            parts.add(new Criteria().orOperator(textOr));
        }
        return parts;
    }

    private Set<Permission> resolvePermissions(Role role, Set<Permission> requested) {
        if (requested == null || requested.isEmpty()) {
            return EnumSet.copyOf(Permission.defaultsFor(role));
        }
        Set<Permission> result = EnumSet.noneOf(Permission.class);
        requested.stream().filter(p -> p.getRole() == role).forEach(result::add);
        return result;
    }

    private void requireFor(Role role) {
        switch (role) {
            case SELLER -> CurrentUser.require(Permission.SELLER_VERIFY);
            case BUYER -> CurrentUser.require(Permission.BUYER_MANAGE);
            case ADMIN -> CurrentUser.require(Permission.USER_ADMIN);
        }
    }

    private User user(String userId) {
        return userRepository.findById(userId).orElseThrow(() -> BusinessException.notFound("User not found"));
    }

    private static String dashboardFor(Role role) {
        return switch (role) {
            case SELLER -> "/seller/dashboard";
            case BUYER -> "/buyer/dashboard";
            case ADMIN -> "/admin/dashboard";
        };
    }

    private static String nz(String value) {
        return value == null ? "" : value;
    }
}
