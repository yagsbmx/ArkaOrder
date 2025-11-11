package com.example.arkaorder.infraestructure.adapter.out.cartclient;

import com.example.arkaorder.domain.ports.out.CartPort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import feign.FeignException;
import lombok.RequiredArgsConstructor;

import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class CartFeignAdapter implements CartPort {

    private final CartFeignClient client;

    @Override
    public CartData getCartByUserId(Long userId) {
        try {
            var dto = client.getActiveCartByUser(userId);

            var items = (dto.getItems() == null)
                    ? java.util.List.<CartItem>of()
                    : dto.getItems().stream()
                    .map(i -> new CartItem(
                            i.getProductId(),
                            i.getName(),
                            i.getQuantity(),
                            i.getPrice()
                    ))
                    .collect(Collectors.toList());

            return new CartData(
                    dto.getId(),
                    dto.getUserId(),
                    dto.getStatus(),
                    items,
                    dto.getTotalPrice()
            );

        } catch (FeignException.NotFound e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Carrito activo no encontrado para el usuario " + userId);
        }
    }

    @Override
    public void completeCartByUserId(Long userId) {
        client.completeCartByUserId(userId);
    }
}
