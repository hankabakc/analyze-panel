package com.hankabakc.analyzepanel.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * OtpVerifyRequest: OTP doğrulama isteği için veri transfer nesnesi (DTO).
 * OWASP 2026 / T-003: Telefon numarası tam 10 haneli, OTP kodu tam 6 haneli rakam olmalıdır.
 * T-007: rememberMe bayrağı (isteğe bağlı, varsayılan false) ile 30 günlük uzun oturum talep edilebilir.
 */
public record OtpVerifyRequest(
    @NotBlank(message = "Telefon numarası boş bırakılamaz")
    @Pattern(regexp = "^[0-9]{10}$", message = "Telefon numarası 10 haneli olmalıdır")
    String phoneNumber,

    @NotBlank(message = "Doğrulama kodu boş bırakılamaz")
    @Pattern(regexp = "^[0-9]{6}$", message = "Doğrulama kodu 6 haneli rakam olmalıdır")
    String code,

    Boolean rememberMe
) {
    public OtpVerifyRequest(String phoneNumber, String code) {
        this(phoneNumber, code, false);
    }

    public boolean isRememberMe() {
        return Boolean.TRUE.equals(rememberMe);
    }
}
