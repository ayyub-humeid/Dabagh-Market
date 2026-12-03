package com.supermarket.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** One money movement on an account. amount is positive for money in, negative for money out. */
public record Movement(LocalDateTime dateTime, String type, String details, BigDecimal amount) {
}
