package com.hankabakc.analyzepanel.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * OtpVerifyRequest: OTP doğrulama isteği için veri transfer nesnesi (DTO).
 * OWASP 2026: Kod formatı katı regex ile 6 haneli rakam olarak sınırlandırılır.
 */
public record OtpVerifyRequest(
    @NotBlank(message = "Telefon numarası boş bırakılamaz")
    @Size(min = 10, max = 15, message = "Geçerli bir telefon numarası giriniz")
    String phoneNumber,

    @NotBlank(message = "Doğrulama kodu boş bırakılamaz")
    @Pattern(regexp = "^[0-9]{6}$", message = "Doğrulama kodu 6 haneli rakam olmalıdır")
    String code
) {}
