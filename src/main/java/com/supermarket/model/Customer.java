package com.supermarket.model;

public record Customer(
        long id,
        String name,
        String phone,
        String notes) {
}
