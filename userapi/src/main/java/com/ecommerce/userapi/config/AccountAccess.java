package com.ecommerce.userapi.config;

import com.ecommerce.userapi.repository.EnderecoRepository;
import org.springframework.security.core.Authentication;
import java.util.Objects;

final class AccountAccess {
    private final EnderecoRepository addresses;

    AccountAccess(EnderecoRepository addresses) {
        this.addresses = addresses;
    }

    boolean ownsUser(Authentication authentication, String id) {
        Long account = accountId(authentication);
        Long target = parseId(id);
        return account != null && target != null && account.equals(target);
    }

    boolean ownsAddress(Authentication authentication, String id) {
        Long account = accountId(authentication);
        Long target = parseId(id);
        return account != null && target != null && addresses.findById(target)
                .filter(address -> Objects.equals(account, address.getIdUsuario())).isPresent();
    }

    private Long accountId(Authentication authentication) {
        if (authentication != null && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof AccountIdentity identity) {
            return identity.id();
        }
        return null;
    }

    private Long parseId(String raw) {
        if (raw == null) return null;
        try {
            long id = Long.parseLong(raw);
            return id > 0 ? id : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
