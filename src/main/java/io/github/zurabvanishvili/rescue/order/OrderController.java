package io.github.zurabvanishvili.rescue.order;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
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

    @PostMapping
    public ResponseEntity<OrderView> place(@Valid @RequestBody CreateOrderRequest request) {
        OrderView order = OrderView.from(orderService.placeOrder(request));
        return ResponseEntity.created(URI.create("/orders/" + order.id())).body(order);
    }
}
