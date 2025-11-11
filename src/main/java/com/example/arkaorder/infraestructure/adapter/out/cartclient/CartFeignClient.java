package com.example.arkaorder.infraestructure.adapter.out.cartclient;

import com.example.arkaorder.infraestructure.config.FeignAuthForwardConfig;
import com.example.arkaorder.infraestructure.dto.CartResponseDto;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

@FeignClient(
        name = "shoppingcart-service",
        url = "http://localhost:8081",
        path = "/api/carts",
        configuration = FeignAuthForwardConfig.class
)
public interface CartFeignClient {


    @PostMapping("/complete/user/{userId}")
    void completeCartByUserId(@PathVariable("userId") Long userId);

    @GetMapping("/active/user/{userId}")
    CartResponseDto getActiveCartByUser(@PathVariable("userId") Long userId);

    @PutMapping("/{cartId}/complete")
    void completeCart(@PathVariable("cartId") Long cartId);
}
