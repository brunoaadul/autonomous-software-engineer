package com.ase.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "accounts")
public class Account {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true, length = 254)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 60)
    private String passwordHash;

    @Column(name = "stripe_customer_id", unique = true)
    private String stripeCustomerId;

    @Column(name = "stripe_payment_method_id")
    private String stripePaymentMethodId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Account() {
    }

    public Account(String email, String passwordHash) {
        this.id = UUID.randomUUID();
        this.email = email;
        this.passwordHash = passwordHash;
        this.createdAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getStripeCustomerId() {
        return stripeCustomerId;
    }

    public String getStripePaymentMethodId() {
        return stripePaymentMethodId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public boolean hasSavedPaymentMethod() {
        return stripePaymentMethodId != null;
    }

    public void savePaymentMethod(String customerId, String paymentMethodId) {
        this.stripeCustomerId = customerId;
        this.stripePaymentMethodId = paymentMethodId;
    }
}
