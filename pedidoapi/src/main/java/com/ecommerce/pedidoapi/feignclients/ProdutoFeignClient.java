package com.ecommerce.pedidoapi.feignclients;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;

import com.ecommerce.pedidoapi.model.ProdutoModel;

@Component
@FeignClient(name = "produtoapi", path = "/produto", configuration = StockServiceAuthentication.class)
public interface ProdutoFeignClient {

	
	@GetMapping("id/{id}")
	public ResponseEntity<ProdutoModel> getById(@PathVariable Long id);
	
	@PostMapping("reservarEstoque/{id}/{quantidade}")
	public ResponseEntity<Void> reserveStock(@PathVariable Long id, @PathVariable int quantidade,
            @RequestHeader("Idempotency-Key") String operationId);

    @PostMapping("liberarEstoque/{id}/{quantidade}")
    ResponseEntity<Void> releaseStock(@PathVariable("id") Long id, @PathVariable("quantidade") int quantidade,
            @RequestHeader("Idempotency-Key") String operationId);
	
}
