package com.sidbi.bds.notification.repository;

import com.sidbi.bds.notification.domain.PlatformSetting;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface PlatformSettingRepository extends MongoRepository<PlatformSetting, String> {

    Optional<PlatformSetting> findByKey(String key);

    boolean existsByKey(String key);

    List<PlatformSetting> findAllByOrderByGroupAscKeyAsc();

    List<PlatformSetting> findByPublicSettingTrue();
}
