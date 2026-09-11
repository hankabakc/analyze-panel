package com.hankabakc.analyzepanel.auth.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * OtpCode: Telefon doğrulaması için üretilen tek kullanımlık kodları tutardı.
 * T-056: SMS OTP kanalı kaldırılmıştır. Bu sınıf arşiv amaçlı tutulmaktadır (SİLME YASAK kuralı).
 */
@Deprecated
public class OtpCode {

    private UUID id;
    private String phoneNumber;
    private String code;
    private LocalDateTime expiryDate;
    private boolean used;
    private boolean verified = false;
    private int attempts = 0;
    private LocalDateTime createdAt;

    public OtpCode() {}

    public OtpCode(UUID id, String phoneNumber, String code, LocalDateTime expiryDate) {
        this.id = id;
        this.phoneNumber = phoneNumber;
        this.code = code;
        this.expiryDate = expiryDate;
        this.used = false;
        this.verified = false;
        this.attempts = 0;
        this.createdAt = LocalDateTime.now();
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public String getPhoneNumber() { return phoneNumber; }
    public void setPhoneNumber(String phoneNumber) { this.phoneNumber = phoneNumber; }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public LocalDateTime getExpiryDate() { return expiryDate; }
    public void setExpiryDate(LocalDateTime expiryDate) { this.expiryDate = expiryDate; }

    public boolean isUsed() { return used; }
    public void setUsed(boolean used) { this.used = used; }

    public boolean isVerified() { return verified; }
    public void setVerified(boolean verified) { this.verified = verified; }

    public int getAttempts() { return attempts; }
    public void setAttempts(int attempts) { this.attempts = attempts; }

    public LocalDateTime getCreatedAt() { return createdAt; }

    /**
     * setCreatedAt: Yalnızca entegrasyon testlerinde zaman yolculuğu (cooldown simülasyonu) yapmak
     * için kullanılır. Üretim ortamında @Column(updatable = false) sayesinde veritabanında güncellenemez.
     */
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
