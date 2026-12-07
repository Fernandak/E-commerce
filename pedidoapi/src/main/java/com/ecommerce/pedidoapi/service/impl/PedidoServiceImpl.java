package com.ecommerce.pedidoapi.service.impl;

import com.ecommerce.pedidoapi.dto.CreateOrderRequest;
import com.ecommerce.pedidoapi.enums.StatusPedido;
import com.ecommerce.pedidoapi.feignclients.ProdutoFeignClient;
import com.ecommerce.pedidoapi.model.*;
import com.ecommerce.pedidoapi.repository.*;
import com.ecommerce.pedidoapi.service.PedidoService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import java.math.BigDecimal;

@Service
public class PedidoServiceImpl implements PedidoService {
    @Autowired private PedidoRepository pedidoRepository;
    @Autowired private ProdutoFeignClient produtoFeignClient;
    @Autowired private DetalhesPedidoRepository detalhesPedidoRepository;

    @Autowired private OrderWorkflow workflow;

    @Override
    public Optional<PedidoModel> registerPedido(Long accountId, UUID requestKey, CreateOrderRequest request) {
        return Optional.of(workflow.register(accountId, requestKey, request));
    }

    @Override @Transactional(readOnly = true)
    public Optional<PedidoModel> findById(Long id, Long accountId) {
        return pedidoRepository.findByIdPedidoAndIdUsuario(id, accountId).map(this::enrich);
    }

    @Override
    public void deleteById(Long id, Long accountId) {
        workflow.cancel(accountId, id);
    }

    @Override @Transactional(readOnly = true)
    public List<PedidoModel> findAllByStatus(Long accountId, Integer statusPedido) {
        return pedidoRepository.findAllByStatus(accountId, statusPedido).stream().map(this::enrich).toList();
    }

    @Override @Transactional(readOnly = true)
    public List<PedidoModel> findAllByUsuario(Long accountId) {
        return pedidoRepository.findAllByUsuario(accountId).stream().map(this::enrich).toList();
    }

    private PedidoModel enrich(PedidoModel order) {
        var details = detalhesPedidoRepository.findDetalhesPedidoByPedido(order.getIdPedido());
        for (var detail : details) {
            detail.setProdutoModel(produtoFeignClient.getById(detail.getIdProduto()).getBody());
        }
        order.setDetalhesPedidoModel(details);
        return order;
    }
}
