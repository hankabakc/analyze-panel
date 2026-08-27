package com.hankabakc.analyzepanel.membership.dto;

import com.hankabakc.analyzepanel.auth.enums.UserRole;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * CreateUserRequest: Yöneticinin yeni öğretmen veya öğrenci hesabı açması için veri transfer nesnesi (DTO).
 * 
 * <p>Tasarım İlkeleri:</p>
 * <ul>
 *   <li>T-010 / K1: Telefon numarası isteğe bağlıdır (boş veya 10 haneli olabilir).</li>
 *   <li>T-004 / K2 / ENG-12 §2.3: E-posta alanı DTO'da yer almaz; sunucu tarafından ad-soyad ile üretilir.</li>
 *   <li>T-004 / K3: studentClass yalnızca role = STUDENT durumunda zorunludur (servis katmanında denetlenir).</li>
 * </ul>
 */
public record CreateUserRequest(
    @NotBlank(message = "Ad soyad boş bırakılamaz")
    String fullName,

    @Pattern(regexp = "^\\s*$|^[0-9]{10}$", message = "Telefon numarası 10 haneli olmalıdır")
    String phoneNumber,

    @NotNull(message = "Rol seçimi zorunludur")
    UserRole role,

    @Size(max = 20, message = "Sınıf bilgisi en fazla 20 karakter olabilir")
    String studentClass
) {}
