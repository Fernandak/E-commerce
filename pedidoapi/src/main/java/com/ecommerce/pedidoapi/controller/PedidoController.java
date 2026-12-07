package com.ecommerce.pedidoapi.controller;

import com.ecommerce.pedidoapi.config.OrderIdentity;
import com.ecommerce.pedidoapi.dto.CreateOrderRequest;
import com.ecommerce.pedidoapi.model.PedidoModel;
import com.ecommerce.pedidoapi.service.PedidoService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/pedido")
public class PedidoController {
    @Autowired private PedidoService pedidoService;

    @GetMapping("/findall/{idUsuario}")
    public ResponseEntity<List<PedidoModel>> findAll(@PathVariable Long idUsuario,
            @AuthenticationPrincipal OrderIdentity identity) {
        requireOwner(identity, idUsuario);
        List<PedidoModel> list = pedidoService.findAllByUsuario(identity.accountId());
        return list.isEmpty() ? ResponseEntity.notFound().build() : ResponseEntity.ok(list);
    }

    @GetMapping("/{id}")
    public ResponseEntity<PedidoModel> getById(@PathVariable Long id,
            @AuthenticationPrincipal OrderIdentity identity) {
        return pedidoService.findById(id, identity.accountId()).map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/status/{id}/{statusPedido}")
    public ResponseEntity<List<PedidoModel>> getStatus(@PathVariable Long id, @PathVariable Integer statusPedido,
            @AuthenticationPrincipal OrderIdentity identity) {
        requireOwner(identity, id);
        if (statusPedido < 1 || statusPedido > 9) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid order status");
        }
        List<PedidoModel> list = pedidoService.findAllByStatus(identity.accountId(), statusPedido);
        return list.isEmpty() ? ResponseEntity.notFound().build() : ResponseEntity.ok(list);
    }

    @DeleteMapping("/excluir/{id}")
    public ResponseEntity<String> excluirPedido(@PathVariable Long id,
            @AuthenticationPrincipal OrderIdentity identity) {
        pedidoService.deleteById(id, identity.accountId());
        return ResponseEntity.ok("Pedido excluido com sucesso!");
    }

    @PostMapping("/register")
    public ResponseEntity<String> registerPedido(@Valid @RequestBody CreateOrderRequest request,
            @RequestHeader("Idempotency-Key") String key,
            @AuthenticationPrincipal OrderIdentity identity) {
        if (request.idUsuario() != null) requireOwner(identity, request.idUsuario());
        UUID requestKey;
        try {
            requestKey = UUID.fromString(key);
            if (!requestKey.toString().equals(key)) throw new IllegalArgumentException();
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid idempotency key");
        }
        return pedidoService.registerPedido(identity.accountId(), requestKey, request)
                .map(res -> ResponseEntity.status(HttpStatus.CREATED).body("Pedido criado com sucesso"))
                .orElse(ResponseEntity.badRequest().build());
    }

    private void requireOwner(OrderIdentity identity, Long requested) {
        if (identity == null || !Objects.equals(identity.accountId(), requested)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied");
        }
    }
}
