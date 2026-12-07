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

@Service
public class PedidoServiceImpl implements PedidoService {
    @Autowired private PedidoRepository pedidoRepository;
    @Autowired private ProdutoFeignClient produtoFeignClient;
    @Autowired private DetalhesPedidoRepository detalhesPedidoRepository;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Optional<PedidoModel> registerPedido(Long accountId, CreateOrderRequest request) {
        if (accountId == null || accountId <= 0 || request == null
                || (request.idUsuario() != null && !accountId.equals(request.idUsuario()))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied");
        }
        var items = request.detalhesPedidoModel();
        if (items == null || items.isEmpty() || items.size() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid order items");
        }
        Set<Long> seen = new HashSet<>();
        for (var item : items) {
            if (item == null || item.idProduto() == null || item.idProduto() <= 0
                    || item.quantidade() == null || item.quantidade() <= 0
                    || item.quantidade() > Integer.MAX_VALUE || !seen.add(item.idProduto())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid order items");
            }
        }

        // Validate every item before any local or remote mutation.
        Map<Long, ProdutoModel> products = new HashMap<>();
        double total = 0;
        for (var item : items) {
            ProdutoModel product = produtoFeignClient.getById(item.idProduto()).getBody();
            if (product == null || !item.idProduto().equals(product.getIdProduto())
                    || product.getValorUnitario() == null || !Double.isFinite(product.getValorUnitario())
                    || product.getValorUnitario() < 0 || product.getEstoque() < item.quantidade()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Product unavailable");
            }
            products.put(item.idProduto(), product);
            total += product.getValorUnitario() * item.quantidade();
            if (!Double.isFinite(total)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid total");
        }

        PedidoModel order = new PedidoModel();
        order.setIdUsuario(accountId);
        order.setOrderStatus(StatusPedido.AGPAGAMENTO);
        order.setDataCriacao(new Date());
        order.setTotalPedido(total);
        PedidoModel saved = pedidoRepository.save(order);
        List<DetalhesPedidoModel> details = new ArrayList<>();
        for (var item : items) {
            ProdutoModel product = products.get(item.idProduto());
            // Atomic per-product decrement; distributed compensation is still required.
            // Unique key for this attempt. Durable order-level retry/reconciliation remains a release gate.
            String operationId = UUID.randomUUID().toString();
            var stock = produtoFeignClient.reserveStock(item.idProduto(), item.quantidade().intValue(), operationId);
            if (stock == null || !stock.getStatusCode().is2xxSuccessful()) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Stock update unavailable");
            }
            DetalhesPedidoModel detail = new DetalhesPedidoModel();
            detail.setIdPedido(saved.getIdPedido());
            detail.setIdProduto(item.idProduto());
            detail.setQuantidade(item.quantidade());
            detail.setSubTotal(product.getValorUnitario() * item.quantidade());
            details.add(detalhesPedidoRepository.save(detail));
        }
        saved.setDetalhesPedidoModel(details);
        return Optional.of(saved);
    }

    @Override @Transactional(readOnly = true)
    public Optional<PedidoModel> findById(Long id, Long accountId) {
        return pedidoRepository.findByIdPedidoAndIdUsuario(id, accountId).map(this::enrich);
    }

    @Override
    public void deleteById(Long id, Long accountId) {
        if (pedidoRepository.cancelOwnedPending(id, accountId) != 1) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Order unavailable");
        }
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
