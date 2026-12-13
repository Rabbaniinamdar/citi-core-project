
package com.citicore.auth.security;

import com.citicore.auth.entity.Role;
import com.citicore.auth.entity.User;
import com.citicore.auth.repository.UserRepository;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;
import java.util.stream.Collectors;

@Service
public class UserDetailsServiceImpl implements UserDetailsService {

    private final UserRepository userRepo;

    public UserDetailsServiceImpl(UserRepository userRepo) {
        this.userRepo = userRepo;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String email) {

        User user = userRepo.findByEmail(email)
                .orElseThrow(() ->
                        new UsernameNotFoundException("User not found"));

        // Get all permissions from user's roles
        Set<String> permissions = user.getRoles().stream()
                .flatMap(role -> role.getPermissions().stream())
                .map(com.citicore.auth.entity.Permission::getName)
                .collect(Collectors.toSet());

        // Build authorities (roles + permissions)
        var authorities = user.getRoles().stream()
                .map(role -> new SimpleGrantedAuthority(role.getName()))
                .collect(Collectors.toList());

        // Also add permissions as authorities for hasAuthority() checks
        authorities.addAll(
                permissions.stream()
                        .map(permission ->
                                new SimpleGrantedAuthority("PERM_" + permission))
                        .collect(Collectors.toList())
        );

        return new CustomUserDetails(
                user.getId(),
                user.getEmail(),
                user.getPassword(),
                authorities,
                permissions
        );
    }
}
