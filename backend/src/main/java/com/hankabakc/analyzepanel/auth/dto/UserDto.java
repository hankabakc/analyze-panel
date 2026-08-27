package com.hankabakc.analyzepanel.auth.dto;

import com.hankabakc.analyzepanel.auth.enums.UserRole;
import com.hankabakc.analyzepanel.auth.enums.UserStatus;
import java.util.UUID;

/**
 * UserDto: API üzerinden dış dünyaya açılan güvenli kullanıcı veri modelidir.
 * 
 * <p>Mühendislik Standartları:</p>
 * <ul>
 *   <li>OWASP 2026 / T-004: Sensitive Data Exposure (A02) riskini engellemek için telefon bilgisi dönülmez;
 *       öğrencilere ait sınıf/şube bilgisi (studentClass) eklenmiştir.</li>
 *   <li>T-009 / K5: mustChangePassword alanı ile ilk girişte şifre değiştirme zorunluluğu istemciye iletilir.</li>
 * </ul>
 */
public record UserDto(
    UUID id,
    String email,
    String fullName,
    UserRole role,
    UserStatus status,
    String studentClass,
    boolean mustChangePassword
) {
    public UserDto(UUID id, String email, String fullName, UserRole role, UserStatus status, String studentClass) {
        this(id, email, fullName, role, status, studentClass, false);
    }
}
