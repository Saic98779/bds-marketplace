package com.sidbi.bds.catalog.repository;

import com.sidbi.bds.catalog.domain.ServiceCategory;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface ServiceCategoryRepository extends MongoRepository<ServiceCategory, String> {

    List<ServiceCategory> findAllByOrderByDisplayOrderAscNameAsc();

    List<ServiceCategory> findByActiveTrueOrderByDisplayOrderAscNameAsc();

    Optional<ServiceCategory> findByCode(String code);

    boolean existsByCodeIgnoreCase(String code);
}
