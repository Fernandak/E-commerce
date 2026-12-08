package com.ecommerce.pedidoapi.service;

import com.ecommerce.pedidoapi.dto.CreateOrderRequest;
import com.ecommerce.pedidoapi.model.PedidoModel;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PedidoService {
    Optional<PedidoModel> registerPedido(Long accountId, UUID requestKey, CreateOrderRequest request);
    Optional<PedidoModel> findById(Long id, Long accountId);
    void deleteById(Long id, Long accountId);
    List<PedidoModel> findAllByStatus(Long accountId, Integer statusPedido);
    List<PedidoModel> findAllByUsuario(Long accountId);
}
