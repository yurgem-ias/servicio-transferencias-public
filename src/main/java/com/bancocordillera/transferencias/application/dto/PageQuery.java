package com.bancocordillera.transferencias.application.dto;

public record PageQuery(int page, int size) {
    public PageQuery {
        if (page < 0 || size < 1 || size > 500) {
            throw new IllegalArgumentException("Invalid pagination");
        }
    }
}
