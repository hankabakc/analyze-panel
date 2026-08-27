package com.hankabakc.analyzepanel.membership.dto;

import com.hankabakc.analyzepanel.auth.enums.UserRole;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * CreateUserRequest: Yöneticinin yeni öğretmen veya öğrenci hesabı açması için veri transfer nesnesi (DTO).
 * 
 * <p>Tasarım İlkeleri (T-004):</p>
 * <ul>
 *   <li>K1: Yönetici ad soyad, telefon, rol ve öğrenciler için sınıf/şube girer. Şifre alanı yoktur.</li>
 *   <li>K2 / ENG-12 §2.3: E-posta alanı DTO'da yer almaz; sunucu tarafından üretilir.</li>
 *   <li>K3: studentClass yalnızca role = STUDENT durumunda zorunludur (servis katmanında denetlenir).</li>
 * </ul>
 */
public record CreateUserRequest(
    @NotBlank(message = "Ad soyad boş bırakılamaz")
    String fullName,

    @NotBlank(message = "Telefon numarası boş bırakılamaz")
    @Pattern(regexp = "^[0-9]{10}$", message = "Telefon numarası 10 haneli olmalıdır")
    String phoneNumber,

    @NotNull(message = "Rol seçimi zorunludur")
    UserRole role,

    @Size(max = 20, message = "Sınıf bilgisi en fazla 20 karakter olabilir")
    String studentClass
) {}
