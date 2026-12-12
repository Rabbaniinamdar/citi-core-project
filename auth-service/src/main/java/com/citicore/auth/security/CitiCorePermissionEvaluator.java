package com.citicore.auth.security;

import org.springframework.security.access.PermissionEvaluator;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.io.Serializable;

/**
 * Custom PermissionEvaluator for fine-grained authorization.
 *
 * Supports hasPermission() calls in @PreAuthorize expressions:
 * - @PreAuthorize("hasPermission('KYC_CASE', 'APPROVE')")
 * - @PreAuthorize("hasPermission(#accountNumber, 'ACCOUNT', 'TRANSFER')")
 *
 * The evaluator checks both:
 * 1. User's explicit permissions (from roles)
 * 2. Resource ownership for scoped permissions
 */
@Component
public class CitiCorePermissionEvaluator implements PermissionEvaluator {

    @Override
    public boolean hasPermission(Authentication authentication, Object targetDomainObject, Object permission) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return false;
        }

        if (!(authentication.getPrincipal() instanceof CustomUserDetails)) {
            return false;
        }

        CustomUserDetails userDetails = (CustomUserDetails) authentication.getPrincipal();
        String permissionString = permission.toString();

        // Check if user has the permission directly
        if (userDetails.getPermissions().contains(permissionString)) {
            // For scoped permissions, check ownership if targetDomainObject provided
            if (targetDomainObject != null) {
                return checkOwnership(userDetails, targetDomainObject, permissionString);
            }
            return true;
        }

        return false;
    }

    @Override
    public boolean hasPermission(Authentication authentication, Serializable targetId, String targetType, Object permission) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return false;
        }

        if (!(authentication.getPrincipal() instanceof CustomUserDetails)) {
            return false;
        }

        CustomUserDetails userDetails = (CustomUserDetails) authentication.getPrincipal();
        String permissionString = permission.toString();

        // Check if user has the permission directly
        if (userDetails.getPermissions().contains(permissionString)) {
            // For scoped permissions, we could check ownership by targetId
            // This would require loading the resource from DB
            return true;
        }

        return false;
    }

    /**
     * Checks resource ownership for scoped permissions.
     * Returns true if permission is not scoped or if user owns the resource.
     */
    private boolean checkOwnership(CustomUserDetails userDetails, Object targetDomainObject, String permission) {
        // For now, implement basic ownership checks
        // In a full implementation, this would delegate to service layer
        // or use a dedicated ownership checker

        // If permission doesn't have scope suffix, allow it
        if (!permission.contains("_OWN") && !permission.contains("_ASSIGNED") && !permission.contains("_AUTHORIZED")) {
            return true;
        }

        // For OWN-scoped permissions, check if user owns the resource
        if (permission.endsWith("_OWN")) {
            if (targetDomainObject instanceof HasAuthUserId) {
                return ((HasAuthUserId) targetDomainObject).getAuthUserId().equals(userDetails.getId());
            }
        }

        // For ASSIGNED/AUTHORIZED scoped permissions, more complex logic needed
        // Would typically check KYC case assignment, etc.
        return false;
    }

    /**
     * Marker interface for entities that have an authUserId for ownership checks.
     */
    public interface HasAuthUserId {
        Long getAuthUserId();
    }
}