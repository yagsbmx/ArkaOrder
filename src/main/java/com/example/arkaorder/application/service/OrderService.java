package com.example.arkaorder.application.service;

import com.example.arkaorder.domain.enums.OrderStatus;
import com.example.arkaorder.domain.model.Order;
import com.example.arkaorder.domain.model.OrderItem;
import com.example.arkaorder.domain.ports.in.OrderUseCase;
import com.example.arkaorder.domain.ports.out.OrderRepositoryPort;
import com.example.arkaorder.domain.ports.out.ProductPort;
import com.example.arkaorder.domain.ports.out.UserPort;
import com.example.arkaorder.domain.ports.out.CartPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class OrderService implements OrderUseCase {

    private final OrderRepositoryPort orders;
    private final ProductPort products;
    private final UserPort users;
    private final CartPort carts;

    @Override
    @Transactional
    public Order createOrderFromCart(Long userId) {
        try {
            var cart = carts.getCartByUserId(userId);
            if (cart == null || cart.items() == null || cart.items().isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El carrito está vacío");
            }

            var items = new java.util.ArrayList<OrderItem>();
            var total = BigDecimal.ZERO;

            for (var it : cart.items()) {
                if (!products.isAvailable(it.productId(), it.quantity())) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Stock insuficiente para producto " + it.productId());
                }
                var price = products.getPrice(it.productId());
                items.add(OrderItem.builder()
                        .productId(it.productId())
                        .quantity(it.quantity())
                        .unitPrice(price)
                        .build());
                total = total.add(price.multiply(BigDecimal.valueOf(it.quantity())));
            }

            var order = Order.builder()
                    .clientId(userId)
                    .items(items)
                    .status(OrderStatus.PENDING_PAYMENT)
                    .totalAmount(total)
                    .orderDate(LocalDateTime.now())
                    .build();

            var created = orders.save(order);
            try { carts.completeCartByUserId(userId); } catch (Exception ignored) {}
            return created;

        } catch (feign.FeignException.NotFound e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Carrito activo no encontrado para el usuario " + userId);
        }
    }

    @Override
    @Transactional
    public Order createOrder(final Order order) {
        if (order.getClientId() == null || !users.existsAndActive(order.getClientId())) {
            throw new IllegalArgumentException("User not found or inactive: " + order.getClientId());
        }
        computeTotals(order);
        order.setStatus(OrderStatus.PENDING_PAYMENT);
        order.setOrderDate(LocalDateTime.now());
        for (OrderItem it : order.getItems()) {
            if (!products.isAvailable(it.getProductId(), it.getQuantity())) {
                throw new IllegalArgumentException("Insufficient stock for product " + it.getProductId());
            }
        }
        var createdOrder = orders.save(order);
        try { carts.completeCartByUserId(order.getClientId()); } catch (Exception ignored) {}
        return createdOrder;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Order> getOrderById(Long id) {
        return orders.findById(id);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Order> list() {
        return orders.findAll();
    }

    @Override
    @Transactional
    public Order updateOrder(Long id, Order incoming) {
        Order current = orders.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Order not found: " + id));
        ensurePendingPayment(current);
        if (incoming.getItems() != null && !incoming.getItems().isEmpty()) {
            current.setItems(incoming.getItems());
            computeTotals(current);
        }
        return orders.update(id, current);
    }

    @Override
    @Transactional
    public void deleteOrder(Long id) {
        Order current = orders.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Order not found: " + id));
        ensurePendingPayment(current);
        orders.deleteById(id);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Order> findByStatus(OrderStatus status) {
        return orders.findByStatus(status);
    }

    private void computeTotals(Order order) {
        if (order.getItems() == null || order.getItems().isEmpty()) {
            throw new IllegalArgumentException("Order must contain at least one item");
        }
        BigDecimal total = BigDecimal.ZERO;
        for (OrderItem it : order.getItems()) {
            if (it.getQuantity() == null || it.getQuantity() <= 0) {
                throw new IllegalArgumentException("Quantity must be >= 1 for product " + it.getProductId());
            }
            if (it.getUnitPrice() == null) {
                it.setUnitPrice(products.getPrice(it.getProductId()));
            }
            BigDecimal line = it.getUnitPrice().multiply(BigDecimal.valueOf(it.getQuantity()));
            it.setTotalPrice(line);
            total = total.add(line);
        }
        order.setTotalAmount(total);
    }

    @Override
    @Transactional
    public Order updateStatus(Long id, OrderStatus newStatus) {
        Order current = orders.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Order not found: " + id));
        OrderStatus old = current.getStatus();
        if (old == newStatus) return current;
        if (old == OrderStatus.CANCELLED) throw new IllegalArgumentException("Cancelled orders cannot change status");

        if (old == OrderStatus.PENDING_PAYMENT && newStatus == OrderStatus.CANCELLED) {
            current.setStatus(OrderStatus.CANCELLED);
            return orders.update(id, current);
        }

        if (old == OrderStatus.PENDING_PAYMENT && newStatus == OrderStatus.CONFIRMED) {
            for (OrderItem it : current.getItems()) {
                products.decrementStock(it.getProductId(), it.getQuantity());
            }
            current.setStatus(OrderStatus.CONFIRMED);
            return orders.update(id, current);
        }

        if (old == OrderStatus.CONFIRMED && newStatus == OrderStatus.CANCELLED) {
            for (OrderItem it : current.getItems()) {
                products.incrementStock(it.getProductId(), it.getQuantity());
            }
            current.setStatus(OrderStatus.CANCELLED);
            return orders.update(id, current);
        }

        if (old == OrderStatus.CONFIRMED && newStatus == OrderStatus.SHIPPED) {
            current.setStatus(OrderStatus.SHIPPED);
            return orders.update(id, current);
        }

        if (old == OrderStatus.SHIPPED && newStatus == OrderStatus.DELIVERED) {
            current.setStatus(OrderStatus.DELIVERED);
            return orders.update(id, current);
        }

        throw new IllegalStateException("Invalid status transition: " + old + " -> " + newStatus);
    }

    @Override
    public String messageFor(OrderStatus status) {
        return switch (status) {
            case PENDING_PAYMENT -> "Su orden está pendiente de pago. Muchas gracias.";
            case CONFIRMED -> "Su orden se confirmó exitosamente.";
            case DISPATCHED -> "Su orden ha sido despachada y está en preparación para envío.";
            case SHIPPED -> "Su orden ya fue enviada y la recibirá pronto.";
            case DELIVERED -> "Su orden fue entregada exitosamente. ¡Gracias por su compra!";
            case RESERVED -> "Su orden ha sido reservada y se procesará pronto.";
            case EXPIRED -> "El tiempo de pago de su orden ha expirado.";
            case CANCELLED -> "Su orden ha sido cancelada.";
            default -> "Estado de orden desconocido.";
        };
    }

    @Transactional
    @Override
    public Order removeItem(Long orderId, Long productId, int quantity) {
        if (quantity <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "quantity debe ser > 0");
        Order current = orders.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Orden no encontrada"));
        OrderItem item = current.getItems().stream()
                .filter(i -> i.getProductId().equals(productId))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Producto no existe en la orden"));
        if (quantity > item.getQuantity())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "quantity mayor al del ítem");

        if (current.getStatus() == OrderStatus.PENDING_PAYMENT) {
            item.setQuantity(item.getQuantity() - quantity);
            if (item.getQuantity() == 0) current.getItems().remove(item);
            computeTotals(current);
            return orders.update(orderId, current);
        }

        if (current.getStatus() == OrderStatus.CONFIRMED) {
            products.incrementStock(productId, quantity);
            item.setQuantity(item.getQuantity() - quantity);
            if (item.getQuantity() == 0) current.getItems().remove(item);
            computeTotals(current);
            return orders.update(orderId, current);
        }

        throw new ResponseStatusException(HttpStatus.CONFLICT,
                "No se puede eliminar ítems cuando la orden está en estado " + current.getStatus());
    }

    private void ensurePendingPayment(Order current) {
        if (current.getStatus() != OrderStatus.PENDING_PAYMENT) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Solo se permiten cambios cuando la orden está en PENDING_PAYMENT. Estado actual: " + current.getStatus()
            );
        }
    }
}
