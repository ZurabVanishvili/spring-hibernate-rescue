package io.github.zurabvanishvili.rescue.order;

import io.github.zurabvanishvili.rescue.common.BadRequestException;
import io.github.zurabvanishvili.rescue.common.NotFoundException;
import io.github.zurabvanishvili.rescue.common.PageResponse;
import io.github.zurabvanishvili.rescue.customer.Customer;
import io.github.zurabvanishvili.rescue.customer.CustomerRepository;
import io.github.zurabvanishvili.rescue.product.Product;
import io.github.zurabvanishvili.rescue.product.ProductRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class OrderService {

    /** API sort properties; each one is backed by an index (see V3__add_order_sort_indexes.sql). */
    private static final Set<String> SORTABLE = Set.of("id", "createdAt", "total");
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
        Page<Long> ids = orderRepository.findPageOfIds(withStableSort(pageable));
        Page<Order> page = new PageImpl<>(fetchGraphInOrder(ids.getContent()), pageable, ids.getTotalElements());
        return PageResponse.from(page, OrderView::from);
    }

    /** One query for the whole page graph instead of lazy loads per order, customer, line and product. */
    private List<Order> fetchGraphInOrder(List<Long> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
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

    /** Rejects unknown sort properties and appends id as a tie-breaker so pages never overlap or skip rows. */
    private static Pageable withStableSort(Pageable pageable) {
        Sort.Direction tieBreakerDirection = Sort.Direction.ASC;
        for (Sort.Order order : pageable.getSort()) {
            if (!SORTABLE.contains(order.getProperty())) {
                throw new BadRequestException("Cannot sort by '" + order.getProperty() + "'. Allowed: "
                        + new TreeSet<>(SORTABLE));
            }
            tieBreakerDirection = order.getDirection();
        }
        Sort sort = pageable.getSort().getOrderFor("id") != null
                ? pageable.getSort()
                : pageable.getSort().and(Sort.by(tieBreakerDirection, "id"));
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), sort);
    }
}
