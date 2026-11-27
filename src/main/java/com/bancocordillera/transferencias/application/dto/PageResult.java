package com.bancocordillera.transferencias.application.dto;

import java.util.List;

public record PageResult<T>(List<T> content, int page, int size, long totalElements) {
    public PageResult {
        content = List.copyOf(content);
    }

    public boolean hasNext() {
        return (long) (page + 1) * size < totalElements;
    }
}
