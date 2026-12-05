package com.stocklock.product.repository;

import com.stocklock.product.entity.Product;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ProductRepository extends JpaRepository<Product, UUID>, JpaSpecificationExecutor<Product> {

    Page<Product> findByActiveTrue(Pageable pageable);

    Optional<Product> findByIdAndActiveTrue(UUID id);

    List<Product> findBySellerId(UUID sellerId);

    Page<Product> findBySellerId(UUID sellerId, Pageable pageable);

    boolean existsBySellerIdAndSku(UUID sellerId, String sku);

    boolean existsBySellerIdAndSkuAndIdNot(UUID sellerId, String sku, UUID id);
}
