package com.sidbi.bds.catalog.service;

import com.sidbi.bds.catalog.domain.CatalogEnums;
import com.sidbi.bds.catalog.domain.ServiceCategory;
import com.sidbi.bds.catalog.domain.ServiceListing;
import com.sidbi.bds.catalog.domain.ServiceSubcategory;
import com.sidbi.bds.catalog.dto.CategoryDtos;
import com.sidbi.bds.catalog.repository.ServiceCategoryRepository;
import com.sidbi.bds.catalog.repository.ServiceSubcategoryRepository;
import com.sidbi.bds.common.client.NotificationClient;
import com.sidbi.bds.common.client.dto.CategoryRef;
import com.sidbi.bds.common.exception.BusinessException;
import com.sidbi.bds.common.security.CurrentUser;
import com.sidbi.bds.common.security.Permission;
import com.sidbi.bds.common.util.Csv;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class CategoryService {

    private final ServiceCategoryRepository categoryRepository;
    private final ServiceSubcategoryRepository subcategoryRepository;
    private final MongoTemplate mongoTemplate;
    private final NotificationClient notificationClient;
    private final ListingMapper mapper;

    @Transactional(readOnly = true)
    public List<CategoryDtos.CategoryResponse> publicCategories() {
        List<ServiceCategory> categories = categoryRepository.findByActiveTrueOrderByDisplayOrderAscNameAsc();
        List<String> categoryIds = categories.stream().map(ServiceCategory::getId).toList();
        List<ServiceSubcategory> allSubs = subcategoryRepository.findByCategoryIdInOrderByDisplayOrderAsc(categoryIds);
        Map<String, List<ServiceSubcategory>> subsByCategory = allSubs.stream()
                .collect(java.util.stream.Collectors.groupingBy(ServiceSubcategory::getCategoryId));
        Map<String, Long> categoryCounts = categoryCounts();
        Map<String, Long> subcategoryCounts = subcategoryCounts();
        return categories.stream()
                .map(c -> mapper.category(c, subsByCategory.getOrDefault(c.getId(), List.of()), categoryCounts, subcategoryCounts, true))
                .toList();
    }

    @Transactional(readOnly = true)
    public CategoryDtos.CategoryResponse publicCategory(String id) {
        ServiceCategory category = categoryRepository.findById(id)
                .filter(ServiceCategory::isActive)
                .orElseThrow(() -> BusinessException.notFound("Category not found"));
        List<ServiceSubcategory> subs = subcategoryRepository.findByCategoryIdOrderByDisplayOrderAscNameAsc(id);
        return mapper.category(category, subs, categoryCounts(), subcategoryCounts(), true);
    }

    @Transactional(readOnly = true)
    public List<CategoryDtos.CategoryResponse> adminCategories() {
        List<ServiceCategory> categories = categoryRepository.findAllByOrderByDisplayOrderAscNameAsc();
        List<String> categoryIds = categories.stream().map(ServiceCategory::getId).toList();
        List<ServiceSubcategory> allSubs = subcategoryRepository.findByCategoryIdInOrderByDisplayOrderAsc(categoryIds);
        Map<String, List<ServiceSubcategory>> subsByCategory = allSubs.stream()
                .collect(java.util.stream.Collectors.groupingBy(ServiceSubcategory::getCategoryId));
        Map<String, Long> categoryCounts = categoryCounts();
        Map<String, Long> subcategoryCounts = subcategoryCounts();
        return categories.stream()
                .map(c -> mapper.category(c, subsByCategory.getOrDefault(c.getId(), List.of()), categoryCounts, subcategoryCounts, false))
                .toList();
    }

    @Transactional
    public CategoryDtos.CategoryResponse create(CategoryDtos.CategoryRequest request) {
        CurrentUser.require(Permission.CATALOG_MANAGE);
        if (categoryRepository.existsByCodeIgnoreCase(request.code())) {
            throw BusinessException.conflict("A category with this code already exists");
        }
        ServiceCategory category = new ServiceCategory();
        apply(category, request);
        categoryRepository.save(category);
        notificationClient.audit("CATEGORY_CREATED", "CATEGORY", category.getId(), category.getName());
        return mapper.category(category, List.of(), Map.of(), Map.of(), false);
    }

    @Transactional
    public CategoryDtos.CategoryResponse update(String id, CategoryDtos.CategoryRequest request) {
        CurrentUser.require(Permission.CATALOG_MANAGE);
        ServiceCategory category = category(id);
        if (!category.getCode().equalsIgnoreCase(request.code()) && categoryRepository.existsByCodeIgnoreCase(request.code())) {
            throw BusinessException.conflict("A category with this code already exists");
        }
        apply(category, request);
        categoryRepository.save(category);
        notificationClient.audit("CATEGORY_UPDATED", "CATEGORY", id, category.getName());
        List<ServiceSubcategory> subs = subcategoryRepository.findByCategoryIdOrderByDisplayOrderAscNameAsc(id);
        return mapper.category(category, subs, categoryCounts(), subcategoryCounts(), false);
    }

    @Transactional
    public CategoryDtos.CategoryResponse setActive(String id, boolean active) {
        CurrentUser.require(Permission.CATALOG_MANAGE);
        ServiceCategory category = category(id);
        category.setActive(active);
        categoryRepository.save(category);
        notificationClient.audit(active ? "CATEGORY_ACTIVATED" : "CATEGORY_DEACTIVATED", "CATEGORY", id, category.getName());
        List<ServiceSubcategory> subs = subcategoryRepository.findByCategoryIdOrderByDisplayOrderAscNameAsc(id);
        return mapper.category(category, subs, categoryCounts(), subcategoryCounts(), false);
    }

    @Transactional
    public CategoryDtos.CategoryResponse addSubcategory(String categoryId, CategoryDtos.SubcategoryRequest request) {
        CurrentUser.require(Permission.CATALOG_MANAGE);
        ServiceCategory category = category(categoryId);
        List<ServiceSubcategory> existing = subcategoryRepository.findByCategoryIdOrderByDisplayOrderAscNameAsc(categoryId);
        boolean duplicate = existing.stream().anyMatch(s -> s.getName().equalsIgnoreCase(request.name().trim()));
        if (duplicate) {
            throw BusinessException.conflict("Subcategory already exists in this category");
        }
        ServiceSubcategory subcategory = new ServiceSubcategory();
        subcategory.setCategoryId(categoryId);
        applySub(subcategory, request);
        subcategoryRepository.save(subcategory);
        notificationClient.audit("SUBCATEGORY_CREATED", "SUBCATEGORY", subcategory.getId(), subcategory.getName());
        List<ServiceSubcategory> subs = subcategoryRepository.findByCategoryIdOrderByDisplayOrderAscNameAsc(categoryId);
        return mapper.category(category, subs, categoryCounts(), subcategoryCounts(), false);
    }

    @Transactional
    public CategoryDtos.CategoryResponse updateSubcategory(String categoryId, String subcategoryId, CategoryDtos.SubcategoryRequest request) {
        CurrentUser.require(Permission.CATALOG_MANAGE);
        ServiceSubcategory subcategory = subcategoryRepository.findByIdAndCategoryId(subcategoryId, categoryId)
                .orElseThrow(() -> BusinessException.notFound("Subcategory not found"));
        applySub(subcategory, request);
        subcategoryRepository.save(subcategory);
        notificationClient.audit("SUBCATEGORY_UPDATED", "SUBCATEGORY", subcategoryId, subcategory.getName());
        List<ServiceSubcategory> subs = subcategoryRepository.findByCategoryIdOrderByDisplayOrderAscNameAsc(categoryId);
        return mapper.category(category(categoryId), subs, categoryCounts(), subcategoryCounts(), false);
    }

    @Transactional(readOnly = true)
    public CategoryRef resolve(String categoryId, String subcategoryId) {
        if (categoryId == null) return null;
        ServiceCategory category = category(categoryId);
        if (!category.isActive()) {
            throw BusinessException.badRequest("Selected category is not active");
        }
        if (subcategoryId == null) {
            return new CategoryRef(category.getId(), category.getName(), null, null);
        }
        ServiceSubcategory subcategory = subcategoryRepository.findByIdAndCategoryId(subcategoryId, categoryId)
                .orElseThrow(() -> BusinessException.badRequest("Subcategory does not belong to the selected category"));
        return new CategoryRef(category.getId(), category.getName(), subcategory.getId(), subcategory.getName());
    }

    ServiceCategory category(String id) {
        return categoryRepository.findById(id).orElseThrow(() -> BusinessException.notFound("Category not found"));
    }

    private void apply(ServiceCategory category, CategoryDtos.CategoryRequest request) {
        category.setCode(request.code().trim().toUpperCase());
        category.setName(request.name().trim());
        category.setDescription(request.description());
        category.setIcon(request.icon() == null || request.icon().isBlank() ? "category" : request.icon().trim());
        category.setDisplayOrder(request.displayOrder() == null ? 0 : request.displayOrder());
        category.setActive(request.active() == null || request.active());
        category.setMandatoryFields(Csv.join(request.mandatoryFields()));
        category.setEligibilityRules(request.eligibilityRules());
    }

    private static void applySub(ServiceSubcategory subcategory, CategoryDtos.SubcategoryRequest request) {
        subcategory.setName(request.name().trim());
        subcategory.setDescription(request.description());
        subcategory.setDisplayOrder(request.displayOrder() == null ? 0 : request.displayOrder());
        subcategory.setActive(request.active() == null || request.active());
    }

    private Map<String, Long> categoryCounts() {
        Map<String, Long> counts = new HashMap<>();
        List<ServiceListing> approved = mongoTemplate.find(
                Query.query(Criteria.where("status").is(CatalogEnums.ListingStatus.APPROVED)), ServiceListing.class);
        for (ServiceListing l : approved) {
            if (l.getCategoryId() != null) {
                counts.merge(l.getCategoryId(), 1L, Long::sum);
            }
        }
        return counts;
    }

    private Map<String, Long> subcategoryCounts() {
        Map<String, Long> counts = new HashMap<>();
        List<ServiceListing> approved = mongoTemplate.find(
                Query.query(Criteria.where("status").is(CatalogEnums.ListingStatus.APPROVED)), ServiceListing.class);
        for (ServiceListing l : approved) {
            if (l.getSubcategoryId() != null) {
                counts.merge(l.getSubcategoryId(), 1L, Long::sum);
            }
        }
        return counts;
    }
}
