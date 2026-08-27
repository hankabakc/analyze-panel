package com.hankabakc.analyzepanel.auth.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/**
 * RefreshToken: Kullanıcıların uzun süreli oturumlarını yönetmek için kullanılır.
 * T-006 / ENG-11 §2.3: Refresh token rotasyonu ve yeniden kullanım tespiti desteklenir.
 * 
 * <p>İlkeler:</p>
 * <ul>
 *   <li>1. Rotasyon (K1): Yenilemede eski token silinmez; replacedAt zaman damgası vurulur.</li>
 *   <li>2. Yeniden Kullanım Tespiti (K2): replacedAt dolu bir token tekrar sunulursa kullanıcının
 *       tüm token ailesi veritabanından silinir (Token Family Revocation).</li>
 * </ul>
 */
@Entity
@Table(name = "refresh_tokens")
public class RefreshToken {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true)
    private String token;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", referencedColumnName = "id")
    private AppUser user;

    @Column(nullable = false)
    private Instant expiryDate;

    @Column(name = "replaced_at")
    private Instant replacedAt;

    public RefreshToken() {}

    public RefreshToken(String token, AppUser user, Instant expiryDate) {
        this.token = token;
        this.user = user;
        this.expiryDate = expiryDate;
    }

    public RefreshToken(String token, AppUser user, Instant expiryDate, Instant replacedAt) {
        this.token = token;
        this.user = user;
        this.expiryDate = expiryDate;
        this.replacedAt = replacedAt;
    }

    public UUID getId() { return id; }
    public String getToken() { return token; }
    public void setToken(String token) { this.token = token; }
    public AppUser getUser() { return user; }
    public void setUser(AppUser user) { this.user = user; }
    public Instant getExpiryDate() { return expiryDate; }
    public void setExpiryDate(Instant expiryDate) { this.expiryDate = expiryDate; }
    public Instant getReplacedAt() { return replacedAt; }
    public void setReplacedAt(Instant replacedAt) { this.replacedAt = replacedAt; }
}
