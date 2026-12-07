package com.ecommerce.authserver.config;

import com.ecommerce.authserver.model.UserModel;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import java.util.Collection;
import java.util.List;

public final class CustomUserDetails implements UserDetails, CredentialsContainer {
    private static final long serialVersionUID = 1L;
    private final Long accountId;
    private final String email;
    private String password;
    private final boolean enabled;

    public CustomUserDetails(UserModel user) {
        this.accountId = user.getIdUsuario();
        this.email = user.getEmail();
        this.password = user.getPassword();
        this.enabled = user.isAtivo() && accountId != null && accountId > 0;
    }

    public Long getAccountId() { return accountId; }
    @Override public String getUsername() { return email; }
    @Override public String getPassword() { return password; }
    @Override public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("USER"));
    }
    @Override public boolean isEnabled() { return enabled; }
    @Override public boolean isAccountNonExpired() { return true; }
    @Override public boolean isAccountNonLocked() { return true; }
    @Override public boolean isCredentialsNonExpired() { return true; }
    @Override public void eraseCredentials() { password = null; }
}
