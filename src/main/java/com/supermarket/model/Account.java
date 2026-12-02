package com.supermarket.model;

public record Account(
        long id,
        String name,
        String owner,
        String notes) {
}
