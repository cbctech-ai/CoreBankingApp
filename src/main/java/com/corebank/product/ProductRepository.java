package com.corebank.product;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ProductRepository extends JpaRepository<Product, String> {
    List<Product> findByGroupId(String groupId);
    List<Product> findByLine(ProductLine line);
}
