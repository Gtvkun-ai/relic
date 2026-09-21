package com.relic.cart.api;

import com.relic.cart.application.CartModels;
import com.relic.cart.application.CartService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/cart")
public class CartController {

    private final CartService cartService;

    public CartController(CartService cartService) {
        this.cartService = cartService;
    }

    @GetMapping
    CartModels.CartView getCurrentCart() {
        return cartService.getCurrentCart();
    }

    @PostMapping("/items")
    @ResponseStatus(HttpStatus.OK)
    CartModels.CartView addItem(@Valid @RequestBody AddItemRequest request) {
        return cartService.addItem(request.productId(), request.quantity());
    }

    @PutMapping("/items/{productId}")
    CartModels.CartView setQuantity(
            @PathVariable UUID productId,
            @Valid @RequestBody SetQuantityRequest request
    ) {
        return cartService.setQuantity(productId, request.quantity());
    }

    @DeleteMapping("/items/{productId}")
    CartModels.CartView removeItem(@PathVariable UUID productId) {
        return cartService.removeItem(productId);
    }

    @DeleteMapping
    CartModels.CartView clear() {
        return cartService.clearCurrentCart();
    }

    record AddItemRequest(
            @NotNull UUID productId,
            @Min(1) @Max(99) int quantity
    ) {
    }

    record SetQuantityRequest(@Min(1) @Max(99) int quantity) {
    }
}
