package com.example.arkaorder.infraestructure.adapter.web.controller;

import com.example.arkaorder.domain.enums.OrderStatus;
import com.example.arkaorder.domain.ports.in.OrderUseCase;
import com.example.arkaorder.infraestructure.dto.OrderRequestDto;
import com.example.arkaorder.infraestructure.dto.OrderResponseDto;
import com.example.arkaorder.infraestructure.mapper.OrderMapper;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.net.URI;
import java.util.List;
import java.util.Map;

@RestController
@Slf4j
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderUseCase useCase;
    private final OrderMapper mapper;

    @GetMapping("/ping")
    public ResponseEntity<String> ping() {
        return ResponseEntity.ok("order ok");
    }

    @PostMapping(value = "/from-cart/{userId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, String>> createFromCart(@PathVariable Long userId) {
        var created = useCase.createOrderFromCart(userId);
        var location = URI.create("/api/orders/" + created.getId());
        return ResponseEntity.created(location).body(Map.of("message", useCase.messageFor(created.getStatus())));
    }

    @PostMapping(value = "/create", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<OrderResponseDto> createOrder(@Valid @RequestBody OrderRequestDto requestDto) {
        log.debug("Incoming order: clientId={}, items={}",
                requestDto.getClientId(),
                requestDto.getItems() != null ? requestDto.getItems().size() : 0);
        var created = useCase.createOrder(mapper.requestToDomain(requestDto));
        var location = URI.create("/api/orders/" + created.getId());
        return ResponseEntity.created(location).body(mapper.toResponseDto(created));
    }

    @PutMapping("/update/{id}")
    public ResponseEntity<OrderResponseDto> updateOrder(@PathVariable("id") Long id,
                                                        @Valid @RequestBody OrderRequestDto requestDto) {
        var updated = useCase.updateOrder(id, mapper.requestToDomain(requestDto));
        return ResponseEntity.ok(mapper.toResponseDto(updated));
    }

    @GetMapping("/{id}")
    public ResponseEntity<OrderResponseDto> getById(@PathVariable("id") Long id) {
        var order = useCase.getOrderById(id)
                .orElseThrow(() -> new IllegalArgumentException("Order not found: " + id));
        return ResponseEntity.ok(mapper.toResponseDto(order));
    }

    @GetMapping
    public ResponseEntity<List<OrderResponseDto>> listAll() {
        var orders = useCase.list().stream().map(mapper::toResponseDto).toList();
        return ResponseEntity.ok(orders);
    }

    @DeleteMapping("/delete/{id}")
    public ResponseEntity<Void> deleteOrder(@PathVariable("id") Long id) {
        useCase.deleteOrder(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/filter/status/{status}")
    public ResponseEntity<List<OrderResponseDto>> findByStatus(@PathVariable("status") String status) {
        try {
            var st = OrderStatus.fromString(status);
            var list = useCase.findByStatus(st).stream().map(mapper::toResponseDto).toList();
            return ResponseEntity.ok(list);
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Estado inválido: " + status);
        }
    }

    @PutMapping(value = "/{id}/status", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, String>> updateStatus(@PathVariable("id") Long id,
                                                            @RequestParam("status") String status) {
        try {
            var st = OrderStatus.fromString(status);
            var updated = useCase.updateStatus(id, st);
            return ResponseEntity.ok(Map.of("message", useCase.messageFor(updated.getStatus())));
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Estado inválido: " + status);
        }
    }

    @DeleteMapping("/{id}/items/{productId}")
    public ResponseEntity<OrderResponseDto> removeItem(@PathVariable("id") Long id,
                                                       @PathVariable("productId") Long productId,
                                                       @RequestParam("quantity") int quantity) {
        var updated = useCase.removeItem(id, productId, quantity);
        return ResponseEntity.ok(mapper.toResponseDto(updated));
    }
}
