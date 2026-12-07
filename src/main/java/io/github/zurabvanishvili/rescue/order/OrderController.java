package io.github.zurabvanishvili.rescue.order;

import io.github.zurabvanishvili.rescue.common.PageResponse;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

@RestController
@RequestMapping("/orders")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping
    public PageResponse<OrderView> list(
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return PageResponse.from(orderService.list(pageable), OrderView::from);
    }

    @GetMapping("/{id}")
    public OrderView get(@PathVariable long id) {
        return OrderView.from(orderService.get(id));
    }

    @PostMapping
    public ResponseEntity<OrderView> place(@Valid @RequestBody CreateOrderRequest request) {
        OrderView order = OrderView.from(orderService.placeOrder(request));
        return ResponseEntity.created(URI.create("/orders/" + order.id())).body(order);
    }
}
