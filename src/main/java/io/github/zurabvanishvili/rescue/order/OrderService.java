package io.github.zurabvanishvili.rescue.order;

import io.github.zurabvanishvili.rescue.common.BadRequestException;
import io.github.zurabvanishvili.rescue.common.NotFoundException;
import io.github.zurabvanishvili.rescue.common.PageResponse;
import io.github.zurabvanishvili.rescue.customer.Customer;
import io.github.zurabvanishvili.rescue.customer.CustomerRepository;
import io.github.zurabvanishvili.rescue.product.Product;
import io.github.zurabvanishvili.rescue.product.ProductRepository;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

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
    private static final int MAX_ATTEMPTS = 5;
    private static final long MAX_BACKOFF_MILLIS = 20;

    private final OrderRepository orderRepository;
    private final CustomerRepository customerRepository;
    private final ProductRepository productRepository;
    private final TransactionTemplate transactionTemplate;
    private final OptimisticRetry retry = new OptimisticRetry(MAX_ATTEMPTS, MAX_BACKOFF_MILLIS);

    public OrderService(OrderRepository orderRepository, CustomerRepository customerRepository,
                        ProductRepository productRepository, TransactionTemplate transactionTemplate) {
        this.orderRepository = orderRepository;
        this.customerRepository = customerRepository;
        this.productRepository = productRepository;
        this.transactionTemplate = transactionTemplate;
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderView> list(Pageable pageable) {
        List<Order> orders = new ArrayList<>(orderRepository.findAll());
        orders.sort(comparatorFor(pageable.getSort()));
        int from = (int) Math.min(pageable.getOffset(), orders.size());
        int to = Math.min(from + pageable.getPageSize(), orders.size());
        List<Long> pageIds = orders.subList(from, to).stream().map(Order::getId).toList();
        return PageResponse.from(new PageImpl<>(fetchGraphInOrder(pageIds), pageable, orders.size()), OrderView::from);
    }

    /** One query for the whole page graph instead of lazy loads per order, customer, line and product. */
    private List<Order> fetchGraphInOrder(List<Long> ids) {
        Map<Long, Order> byId = orderRepository.findWithCustomerAndLinesByIdIn(ids).stream()
                .collect(Collectors.toMap(Order::getId, Function.identity()));
        return ids.stream().map(byId::get).toList();
    }

    @Transactional(readOnly = true)
    public OrderView get(long id) {
        return orderRepository.findWithCustomerAndLinesById(id)
                .map(OrderView::from)
                .orElseThrow(() -> new NotFoundException("Order", id));
    }

    /**
     * Places the order in its own transaction. Stock is protected by Product.version: if a concurrent order
     * changed the same product first, the whole transaction is retried (bounded); after the last attempt the
     * caller gets a {@link ConcurrentUpdateException} (HTTP 409).
     */
    public OrderView placeOrder(CreateOrderRequest request) {
        return retry.run(() -> transactionTemplate.execute(status -> placeOrderOnce(request)));
    }

    private OrderView placeOrderOnce(CreateOrderRequest request) {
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
        return OrderView.from(orderRepository.save(order));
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
