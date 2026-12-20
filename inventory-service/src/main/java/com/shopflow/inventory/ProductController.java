package com.shopflow.inventory;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Read-only catalogue, handy for checking stock levels while trying the system out. */
@RestController
@RequestMapping("/products")
public class ProductController {

    public record ProductView(String sku, String name, long unitPriceCents, int available) {
    }

    private final ProductRepository products;

    public ProductController(ProductRepository products) {
        this.products = products;
    }

    @GetMapping
    public List<ProductView> list() {
        return products.findAll().stream()
                .map(p -> new ProductView(p.getSku(), p.getName(), p.getUnitPriceCents(), p.getAvailable()))
                .toList();
    }
}
