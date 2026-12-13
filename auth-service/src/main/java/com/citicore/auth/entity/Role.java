package com.citicore.auth.entity;

import jakarta.persistence.*;

import java.util.List;
import java.util.Set;

@Entity
@Table(name = "roles")
public class Role {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String name;

    @ManyToMany(mappedBy = "roles")
    private List<User> users;

    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(
            name = "role_permissions",
            joinColumns = @JoinColumn(name = "role_id"),
            inverseJoinColumns = @JoinColumn(name = "permission_id")
    )
    private Set<com.citicore.auth.entity.Permission> permissions;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public List<User> getUsers() {
        return users;
    }

    public void setUsers(List<User> users) {
        this.users = users;
    }

    public Set<com.citicore.auth.entity.Permission> getPermissions() {
        return permissions;
    }

    public void setPermissions(
            Set<com.citicore.auth.entity.Permission> permissions) {
        this.permissions = permissions;
    }

    // Predefined role constants matching ADR-005
    public static final String ROLE_CUSTOMER = "ROLE_CUSTOMER";
    public static final String ROLE_KYC_OFFICER = "ROLE_KYC_OFFICER";
    public static final String ROLE_KYC_MANAGER = "ROLE_KYC_MANAGER";
    public static final String ROLE_SUPPORT_AGENT = "ROLE_SUPPORT_AGENT";
    public static final String ROLE_OPERATIONS_OFFICER = "ROLE_OPERATIONS_OFFICER";
    public static final String ROLE_COMPLIANCE_OFFICER = "ROLE_COMPLIANCE_OFFICER";
    public static final String ROLE_ADMIN = "ROLE_ADMIN";
    public static final String ROLE_SERVICE = "ROLE_SERVICE";

    // Role hierarchy for authorization
    public static final java.util.Set<String> STAFF_ROLES = java.util.Set.of(
            ROLE_KYC_OFFICER,
            ROLE_KYC_MANAGER,
            ROLE_SUPPORT_AGENT,
            ROLE_OPERATIONS_OFFICER,
            ROLE_COMPLIANCE_OFFICER,
            ROLE_ADMIN,
            ROLE_SERVICE
    );

    public static final java.util.Set<String> KYC_REVIEW_ROLES = java.util.Set.of(
            ROLE_KYC_OFFICER,
            ROLE_KYC_MANAGER
    );

    public static final java.util.Set<String> ADMIN_ROLES = java.util.Set.of(
            ROLE_ADMIN
    );

    // Permission enum matching RBAC documentation
    public enum Permission {
        // Customer Profile
        CUSTOMER_PROFILE_READ("CUSTOMER_PROFILE_READ"),
        CUSTOMER_PROFILE_WRITE("CUSTOMER_PROFILE_WRITE"),
        CUSTOMER_PROFILE_READ_ALL("CUSTOMER_PROFILE_READ_ALL"),

        // KYC Document
        KYC_DOCUMENT_UPLOAD("KYC_DOCUMENT_UPLOAD"),
        KYC_DOCUMENT_READ("KYC_DOCUMENT_READ"),

        // KYC Case
        KYC_CASE_ASSIGN("KYC_CASE_ASSIGN"),
        KYC_CASE_REVIEW("KYC_CASE_REVIEW"),
        KYC_CASE_RECOMMEND("KYC_CASE_RECOMMEND"),
        KYC_CASE_REQUEST_INFO("KYC_CASE_REQUEST_INFO"),
        KYC_CASE_APPROVE("KYC_CASE_APPROVE"),
        KYC_CASE_REJECT("KYC_CASE_REJECT"),
        KYC_CASE_RETURN("KYC_CASE_RETURN"),
        KYC_CASE_ESCALATE("KYC_CASE_ESCALATE"),

        // KYC Audit
        KYC_AUDIT_READ("KYC_AUDIT_READ"),

        // Account
        ACCOUNT_CREATE("ACCOUNT_CREATE"),
        ACCOUNT_READ("ACCOUNT_READ"),
        ACCOUNT_DEPOSIT("ACCOUNT_DEPOSIT"),
        ACCOUNT_WITHDRAW("ACCOUNT_WITHDRAW"),
        ACCOUNT_TRANSFER("ACCOUNT_TRANSFER"),
        ACCOUNT_STATEMENT("ACCOUNT_STATEMENT"),
        ACCOUNT_CLOSE("ACCOUNT_CLOSE"),

        // Transfer
        TRANSFER_INITIATE("TRANSFER_INITIATE"),
        TRANSFER_HISTORY("TRANSFER_HISTORY"),
        TRANSFER_MONITOR("TRANSFER_MONITOR"),

        // Admin
        ADMIN_USER_MANAGE("ADMIN_USER_MANAGE"),
        ADMIN_ROLE_ASSIGN("ADMIN_ROLE_ASSIGN"),
        ADMIN_CONFIG_MANAGE("ADMIN_CONFIG_MANAGE"),

        // Audit
        AUDIT_TRAIL_READ("AUDIT_TRAIL_READ"),

        // Service
        SERVICE_INTERNAL("SERVICE_INTERNAL");

        private final String name;

        Permission(String name) {
            this.name = name;
        }

        public String getName() {
            return name;
        }
    }
}