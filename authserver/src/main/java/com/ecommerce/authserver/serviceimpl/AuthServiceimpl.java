package com.ecommerce.authserver.serviceimpl;

import org.springframework.stereotype.Service;
import com.ecommerce.authserver.service.AuthService;

@Service
public class AuthServiceimpl implements AuthService {
    private final JwtServiceImpl jwtService;
    public AuthServiceimpl(JwtServiceImpl jwtService) { this.jwtService = jwtService; }
    @Override public String generateToken(Long accountId) { return jwtService.generateToken(accountId); }
    @Override public void validateToken(String token) { jwtService.validateToken(token); }
}
