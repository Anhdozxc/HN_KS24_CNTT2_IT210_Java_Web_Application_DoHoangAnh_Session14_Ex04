package com.ecommercepayment.session14_04.service;

import com.ecommercepayment.session14_04.entity.Product;
import com.ecommercepayment.session14_04.repository.ProductRepository;
import java.math.BigDecimal;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

@Component
public class DataInitializer implements CommandLineRunner {

    private final ProductRepository productRepository;

    public DataInitializer(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    @Override
    public void run(String... args) {
        if (productRepository.count() > 0) {
            return;
        }

        productRepository.save(createProduct("Áo thun nam", 180000, 20));
        productRepository.save(createProduct("Giày thể thao", 850000, 10));
        productRepository.save(createProduct("Tai nghe bluetooth", 520000, 15));
    }

    private Product createProduct(String name, int price, int stock) {
        Product product = new Product();
        product.setName(name);
        product.setPrice(BigDecimal.valueOf(price));
        product.setStock(stock);
        product.setActive(true);
        return product;
    }
}

