package io.github.zurabvanishvili.rescue.product;

import io.github.zurabvanishvili.rescue.common.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class ProductService {

    private final ProductRepository productRepository;

    public ProductService(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    @Transactional
    public BulkProductResponse createAll(List<NewProduct> newProducts) {
        List<Product> products = newProducts.stream()
                .map(p -> new Product(p.sku(), p.name(), p.price(), p.stock()))
                .toList();
        productRepository.saveAll(products);
        return new BulkProductResponse(products.size());
    }

    @Transactional(readOnly = true)
    public ProductView get(long id) {
        return productRepository.findById(id)
                .map(ProductView::from)
                .orElseThrow(() -> new NotFoundException("Product", id));
    }
}
