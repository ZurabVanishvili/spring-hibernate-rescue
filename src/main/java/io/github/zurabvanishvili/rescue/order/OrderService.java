package io.github.zurabvanishvili.rescue.order;

import io.github.zurabvanishvili.rescue.common.NotFoundException;
import io.github.zurabvanishvili.rescue.customer.Customer;
import io.github.zurabvanishvili.rescue.customer.CustomerRepository;
import io.github.zurabvanishvili.rescue.product.Product;
import io.github.zurabvanishvili.rescue.product.ProductRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class OrderService {

    private final OrderRepository orderRepository;
    private final CustomerRepository customerRepository;
    private final ProductRepository productRepository;

    public OrderService(OrderRepository orderRepository, CustomerRepository customerRepository,
                        ProductRepository productRepository) {
        this.orderRepository = orderRepository;
        this.customerRepository = customerRepository;
        this.productRepository = productRepository;
    }

    @Transactional
    public Order placeOrder(CreateOrderRequest request) {
        Customer customer = customerRepository.findById(request.customerId())
                .orElseThrow(() -> new NotFoundException("Customer", request.customerId()));
        Order order = new Order(customer, Instant.now());
        for (CreateOrderLine line : request.lines()) {
            Product product = productRepository.findById(line.productId())
                    .orElseThrow(() -> new NotFoundException("Product", line.productId()));
            if (product.getStock() < line.quantity()) {
                throw new InsufficientStockException(product.getSku(), product.getStock(), line.quantity());
            }
            product.setStock(product.getStock() - line.quantity());
            order.addLine(new OrderLine(product, line.quantity(), product.getPrice()));
        }
        return orderRepository.save(order);
    }
}
