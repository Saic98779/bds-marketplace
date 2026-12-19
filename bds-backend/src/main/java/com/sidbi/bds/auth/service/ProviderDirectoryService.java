package com.sidbi.bds.auth.service;

import com.sidbi.bds.auth.domain.Enums;
import com.sidbi.bds.auth.domain.SellerProfile;
import com.sidbi.bds.auth.dto.ProviderDtos;
import com.sidbi.bds.auth.repository.SellerProfileRepository;
import com.sidbi.bds.common.api.PageRequestFactory;
import com.sidbi.bds.common.api.PageResponse;
import com.sidbi.bds.common.exception.BusinessException;
import com.sidbi.bds.common.util.Search;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ProviderDirectoryService {

    private final SellerProfileRepository repository;
    private final MongoTemplate mongoTemplate;
    private final UserMapper mapper;

    public record ProviderFilter(
            String q,
            String state,
            String district,
            String categoryId,
            Enums.ProviderType providerType,
            Integer minExperience,
            String deliveryMode,
            Boolean featured,
            String sort
    ) {
    }

    @Transactional(readOnly = true)
    public PageResponse<ProviderDtos.ProviderCard> search(ProviderFilter filter, int page, int size) {
        Sort sort = switch (filter.sort() == null ? "" : filter.sort()) {
            case "experience" -> Sort.by(Sort.Direction.DESC, "yearsExperience");
            case "rating" -> Sort.by(Sort.Order.desc("averageRating").nullsLast());
            case "name" -> Sort.by(Sort.Direction.ASC, "organisationName");
            case "recent" -> Sort.by(Sort.Direction.DESC, "verifiedAt");
            default -> Sort.by(Sort.Order.desc("featured"), Sort.Order.desc("averageRating").nullsLast(), Sort.Order.asc("organisationName"));
        };
        var pageable = PageRequestFactory.of(page, size, sort);
        Query query = buildQuery(filter);
        long total = mongoTemplate.count(query, SellerProfile.class);
        List<SellerProfile> content = mongoTemplate.find(query.with(pageable), SellerProfile.class);
        Page<SellerProfile> result = new PageImpl<>(content, pageable, total);
        return PageResponse.of(result, mapper::providerCard);
    }

    @Transactional(readOnly = true)
    public ProviderDtos.ProviderProfile profile(String sellerId) {
        SellerProfile profile = repository.findByUserId(sellerId)
                .orElseThrow(() -> BusinessException.notFound("Provider not found"));
        return mapper.providerProfile(profile);
    }

    private Query buildQuery(ProviderFilter filter) {
        List<Criteria> parts = new ArrayList<>();
        // Only return profiles whose user is ACTIVE — query the verifiedAt field being non-null as a proxy,
        // but since UserStatus is in User document (separate), we rely on CatalogSeller.active flag being synced.
        // Filter: verifiedAt is not null (approved sellers have verifiedAt set)
        parts.add(Criteria.where("verifiedAt").ne(null));
        if (filter.q() != null && !filter.q().isBlank()) {
            String regex = "(?i).*" + java.util.regex.Pattern.quote(filter.q()) + ".*";
            parts.add(new Criteria().orOperator(
                    Criteria.where("organisationName").regex(regex),
                    Criteria.where("expertise").regex(regex),
                    Criteria.where("categoryNames").regex(regex),
                    Criteria.where("introduction").regex(regex)));
        }
        if (filter.state() != null && !filter.state().isBlank()) {
            parts.add(new Criteria().orOperator(
                    Criteria.where("state").is(filter.state()),
                    Criteria.where("geographicCoverage").regex(Search.containsExact(filter.state()).replace("%", ".*").replace("_", "."))));
        }
        if (filter.district() != null && !filter.district().isBlank()) {
            parts.add(Criteria.where("district").is(filter.district()));
        }
        if (filter.categoryId() != null && !filter.categoryId().isBlank()) {
            parts.add(Criteria.where("categoryIds").regex(".*," + filter.categoryId() + ",.*"));
        }
        if (filter.providerType() != null) {
            parts.add(Criteria.where("providerType").is(filter.providerType()));
        }
        if (filter.minExperience() != null) {
            parts.add(Criteria.where("yearsExperience").gte(filter.minExperience()));
        }
        if (filter.deliveryMode() != null && !filter.deliveryMode().isBlank()) {
            parts.add(Criteria.where("deliveryModes").regex(Search.containsExact(filter.deliveryMode()).replace("%", ".*").replace("_", ".")));
        }
        if (Boolean.TRUE.equals(filter.featured())) {
            parts.add(Criteria.where("featured").is(true));
        }
        Criteria criteria = parts.isEmpty() ? new Criteria() : new Criteria().andOperator(parts);
        return new Query(criteria);
    }
}
