package com.hankabakc.analyzepanel.auth.entity;

import com.hankabakc.analyzepanel.auth.enums.UserRole;
import com.hankabakc.analyzepanel.auth.enums.UserStatus;
import com.hankabakc.analyzepanel.core.security.PiiConverter;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.UUID;

/**
 * AppUser: Sistemdeki tüm kullanıcıların (Öğrenci, Öğretmen, Yönetici) temel varlık nesnesidir.
 * 
 * <p>Mühendislik Standartları:</p>
 * <ul>
 *   <li>ENG-13 §1 / APP-01 §2.1: Parola (password) sütunu tamamen kaldırılmıştır (V18). Kimlik doğrulama
 *       tek akışlı Telefon + SMS OTP ile yapılır.</li>
 *   <li>T-008 / K4: 15 dakikalık hesap kilidi kaldırıldığı için lockTime ve failedLoginAttempts sütunları
 *       kaldırılmıştır (V22). Kaba kuvvet koruması telefon bazlı kademeli gecikme ile yürütülür.</li>
 *   <li>ENG-13 §1: Kişisel veriler (PII - fullName) AES-256 (PiiConverter) ile veritabanında şifrelenir.</li>
 *   <li>T-004: Öğrenciler için studentClass zorunludur, öğretmenlerde null tutulur.</li>
 * </ul>
 */
@Entity
@Table(name = "app_users")
public class AppUser {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true, length = 150)
    private String email;

    @Column(name = "phone_number", unique = true, length = 20)
    private String phoneNumber;

    @Convert(converter = PiiConverter.class)
    @Column(name = "full_name", length = 500)
    private String fullName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserRole role;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserStatus status;

    @Column(name = "student_class", length = 20)
    private String studentClass;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public AppUser() {
    }

    public AppUser(String email, String phoneNumber, String fullName, UserRole role, UserStatus status) {
        this(null, email, phoneNumber, fullName, role, status, null);
    }

    public AppUser(String email, String phoneNumber, String fullName, UserRole role, UserStatus status, String studentClass) {
        this(null, email, phoneNumber, fullName, role, status, studentClass);
    }

    public AppUser(UUID id, String email, String phoneNumber, String fullName, UserRole role, UserStatus status) {
        this(id, email, phoneNumber, fullName, role, status, null);
    }

    public AppUser(UUID id, String email, String phoneNumber, String fullName, UserRole role, UserStatus status, String studentClass) {
        this.id = id;
        this.email = email;
        this.phoneNumber = phoneNumber;
        this.fullName = fullName;
        this.role = role;
        this.status = status;
        this.studentClass = studentClass;
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getPhoneNumber() { return phoneNumber; }
    public void setPhoneNumber(String phoneNumber) { this.phoneNumber = phoneNumber; }

    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }

    public UserRole getRole() { return role; }
    public void setRole(UserRole role) { this.role = role; }

    public UserStatus getStatus() { return status; }
    public void setStatus(UserStatus status) { this.status = status; }

    public String getStudentClass() { return studentClass; }
    public void setStudentClass(String studentClass) { this.studentClass = studentClass; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        AppUser appUser = (AppUser) o;
        return Objects.equals(id, appUser.id) && Objects.equals(email, appUser.email);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, email);
    }

    @Override
    public String toString() {
        return "AppUser{" +
                "id=" + id +
                ", email='" + maskEmail(email) + '\'' +
                ", fullName='" + fullName + '\'' +
                ", role=" + role +
                ", status=" + status +
                ", studentClass='" + studentClass + '\'' +
                '}';
    }

    private String maskEmail(String email) {
        if (email == null || !email.contains("@")) return "****";
        return email.replaceAll("(^[^@]{3}|(?!^)\\G)[^@]", "$1*");
    }
}
