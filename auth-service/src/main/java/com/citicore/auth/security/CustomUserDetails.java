package com.citicore.auth.security;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.List;
import java.util.Set;

public class CustomUserDetails implements UserDetails {

    private Long id;
    private String email;
    private String password;
    private List<? extends GrantedAuthority> authorities;
    private Set<String> permissions;

    public CustomUserDetails(Long id, String email, String password,
                             List<? extends GrantedAuthority> authorities,
                             Set<String> permissions) {
        this.id = id;
        this.email = email;
        this.password = password;
        this.authorities = authorities;
        this.permissions = permissions;
    }

    public Long getId() { return id; }
    public String getEmail() { return email; }
    public Set<String> getPermissions() { return permissions; }

    @Override
    public String getUsername() {
        return email;
    }

    @Override
    public String getPassword() {
        return password;
    }

    @Override
    public List<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override public boolean isAccountNonExpired() { return true; }
    @Override public boolean isAccountNonLocked() { return true; }
    @Override public boolean isCredentialsNonExpired() { return true; }
    @Override public boolean isEnabled() { return true; }
}