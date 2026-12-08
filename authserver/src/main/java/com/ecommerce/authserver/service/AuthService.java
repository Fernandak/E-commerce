package com.ecommerce.authserver.service;

public interface AuthService {
    String generateToken(Long accountId);
    void validateToken(String token);
}
