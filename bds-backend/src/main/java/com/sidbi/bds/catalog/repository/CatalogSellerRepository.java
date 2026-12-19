package com.sidbi.bds.catalog.repository;

import com.sidbi.bds.catalog.domain.CatalogSeller;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;

public interface CatalogSellerRepository extends MongoRepository<CatalogSeller, String> {

    List<CatalogSeller> findBySellerIdIn(Collection<String> ids);

    long countByActiveTrue();
}
