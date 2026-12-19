package com.sidbi.bds.catalog.repository;

import com.sidbi.bds.catalog.domain.ServiceSubcategory;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface ServiceSubcategoryRepository extends MongoRepository<ServiceSubcategory, String> {

    Optional<ServiceSubcategory> findByIdAndCategoryId(String id, String categoryId);

    List<ServiceSubcategory> findByCategoryIdOrderByDisplayOrderAscNameAsc(String categoryId);

    List<ServiceSubcategory> findByCategoryIdInOrderByDisplayOrderAsc(java.util.Collection<String> categoryIds);
}
