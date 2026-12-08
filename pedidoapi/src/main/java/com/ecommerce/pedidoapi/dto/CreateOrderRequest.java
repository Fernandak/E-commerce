package com.ecommerce.pedidoapi.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record CreateOrderRequest(Long idUsuario,
        @NotEmpty @Size(max = 100) List<@NotNull @Valid Item> detalhesPedidoModel) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Item(@NotNull @Positive Long idProduto,
            @NotNull @Min(1) @Max(Integer.MAX_VALUE) Long quantidade) {}
}
