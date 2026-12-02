package com.supermarket.model;

import java.time.LocalDateTime;

public record History(
        long id,
        String tableName,
        long recordId,
        HistoryAction action,
        String oldValues,
        String newValues,
        LocalDateTime dateTime) {
}
