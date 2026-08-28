package com.hankabakc.analyzepanel.membership.dto;

import com.hankabakc.analyzepanel.auth.enums.UserRole;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * CreateUserRequest: Yöneticinin yeni öğretmen veya öğrenci hesabı açması için veri transfer nesnesi (DTO).
 * 
 * <p>Tasarım İlkeleri:</p>
 * <ul>
 *   <li>T-010 / K1: Telefon numarası isteğe bağlıdır (boş veya 10 haneli olabilir).</li>
 *   <li>T-004 / K2 / ENG-12 §2.3: E-posta alanı DTO'da yer almaz; sunucu tarafından ad-soyad ile üretilir.</li>
 *   <li>T-016 / S-010: Sınıf seviyesi (grade) 5 ile 12 arasında tam sayıdır, yalnızca role = STUDENT durumunda zorunludur.</li>
 * </ul>
 */
public record CreateUserRequest(
    @NotBlank(message = "Ad soyad boş bırakılamaz")
    String fullName,

    @Pattern(regexp = "^\\s*$|^[0-9]{10}$", message = "Telefon numarası 10 haneli olmalıdır")
    String phoneNumber,

    @NotNull(message = "Rol seçimi zorunludur")
    UserRole role,

    @Min(value = 5, message = "Sınıf seviyesi en az 5 olmalıdır.")
    @Max(value = 12, message = "Sınıf seviyesi en fazla 12 olabilir.")
    Integer grade
) {}
