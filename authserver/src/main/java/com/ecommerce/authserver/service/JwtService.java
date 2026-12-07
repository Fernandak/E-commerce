package com.ecommerce.authserver.service;

public interface JwtService {
    void validateToken(String token);
    String generateToken(Long accountId);
}
