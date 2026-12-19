package com.sidbi.bds.auth.repository;

import com.sidbi.bds.auth.domain.Enums;
import com.sidbi.bds.auth.domain.User;
import com.sidbi.bds.common.security.Role;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface UserRepository extends MongoRepository<User, String> {

    Optional<User> findByEmailHash(String emailHash);

    Optional<User> findByMobileHash(String mobileHash);

    boolean existsByEmailHash(String emailHash);

    boolean existsByMobileHash(String mobileHash);

    boolean existsByRole(Role role);

    long countByRole(Role role);

    long countByRoleAndStatus(Role role, Enums.UserStatus status);

    java.util.List<User> findByCatalogSyncPendingTrue();

    java.util.List<User> findByRoleAndCreatedAtAfter(Role role, java.time.LocalDateTime since);
}
