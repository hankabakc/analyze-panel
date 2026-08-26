package com.hankabakc.analyzepanel.auth.dto;

import com.hankabakc.analyzepanel.auth.enums.UserRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * RegisterRequest: Yeni kullanıcı kayıt veri transfer nesnesi (DTO).
 * Şifre yerine telefon doğrulaması sağlayan 6 haneli OTP kodu içerir.
 */
public record RegisterRequest(
    @NotBlank(message = "E-posta adresi boş bırakılamaz")
    @Email(message = "Geçerli bir e-posta adresi giriniz")
    String email,

    @NotBlank(message = "Telefon numarası boş bırakılamaz")
    @Size(min = 10, max = 15, message = "Geçerli bir telefon numarası giriniz")
    String phoneNumber,

    @NotBlank(message = "Ad soyad boş bırakılamaz")
    String fullName,

    @NotBlank(message = "Doğrulama kodu boş bırakılamaz")
    @Pattern(regexp = "^[0-9]{6}$", message = "Doğrulama kodu 6 haneli rakam olmalıdır")
    String code,

    @NotNull(message = "Rol seçimi zorunludur")
    UserRole role
) {}
