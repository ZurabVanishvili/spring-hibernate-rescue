package io.github.zurabvanishvili.rescue.order;

import io.github.zurabvanishvili.rescue.common.BadRequestException;
import io.github.zurabvanishvili.rescue.common.NotFoundException;
import io.github.zurabvanishvili.rescue.customer.Customer;
import io.github.zurabvanishvili.rescue.customer.CustomerRepository;
import io.github.zurabvanishvili.rescue.product.Product;
import io.github.zurabvanishvili.rescue.product.ProductRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class OrderService {

    private static final Map<String, Comparator<Order>> SORTABLE = Map.of(
            "id", Comparator.comparing(Order::getId),
            "createdAt", Comparator.comparing(Order::getCreatedAt),
            "total", Comparator.comparing(Order::getTotal));

    private final OrderRepository orderRepository;
    private final CustomerRepository customerRepository;
    private final ProductRepository productRepository;

    public OrderService(OrderRepository orderRepository, CustomerRepository customerRepository,
                        ProductRepository productRepository) {
        this.orderRepository = orderRepository;
        this.customerRepository = customerRepository;
        this.productRepository = productRepository;
    }

    @Transactional(readOnly = true)
    public Page<Order> list(Pageable pageable) {
        List<Order> orders = new ArrayList<>(orderRepository.findAll());
        orders.sort(comparatorFor(pageable.getSort()));
        int from = (int) Math.min(pageable.getOffset(), orders.size());
        int to = Math.min(from + pageable.getPageSize(), orders.size());
        List<Long> pageIds = orders.subList(from, to).stream().map(Order::getId).toList();
        return new PageImpl<>(fetchGraphInOrder(pageIds), pageable, orders.size());
    }

    /** One query for the whole page graph instead of lazy loads per order, customer, line and product. */
    private List<Order> fetchGraphInOrder(List<Long> ids) {
        Map<Long, Order> byId = orderRepository.findWithCustomerAndLinesByIdIn(ids).stream()
                .collect(Collectors.toMap(Order::getId, Function.identity()));
        return ids.stream().map(byId::get).toList();
    }

    @Transactional(readOnly = true)
    public Order get(long id) {
        return orderRepository.findById(id).orElseThrow(() -> new NotFoundException("Order", id));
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

    private static Comparator<Order> comparatorFor(Sort sort) {
        Comparator<Order> comparator = null;
        for (Sort.Order order : sort.and(Sort.by("id"))) {
            Comparator<Order> next = SORTABLE.get(order.getProperty());
            if (next == null) {
                throw new BadRequestException("Cannot sort by '" + order.getProperty() + "'. Allowed: "
                        + SORTABLE.keySet());
            }
            if (order.isDescending()) {
                next = next.reversed();
            }
            comparator = comparator == null ? next : comparator.thenComparing(next);
        }
        return comparator;
    }
}
