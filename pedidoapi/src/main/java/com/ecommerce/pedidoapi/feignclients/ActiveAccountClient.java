package com.ecommerce.pedidoapi.feignclients;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.http.HttpHeaders;

@FeignClient(name = "userapi", contextId = "activeAccountClient", path = "/user")
public interface ActiveAccountClient {
    @GetMapping("/{id}")
    AccountStatus findActive(@PathVariable("id") Long id,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String bearer);

    @JsonIgnoreProperties(ignoreUnknown = true)
    record AccountStatus(Long idUsuario, Boolean ativo) {}
}
