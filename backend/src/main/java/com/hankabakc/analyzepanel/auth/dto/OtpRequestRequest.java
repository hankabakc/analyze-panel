package com.hankabakc.analyzepanel.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * OtpRequestRequest: OTP talep isteği için veri transfer nesnesi (DTO).
 * OWASP 2026 / T-003: Telefon numarası tam 10 haneli rakam formatında doğrulanır.
 */
public record OtpRequestRequest(
    @NotBlank(message = "Telefon numarası boş bırakılamaz")
    @Pattern(regexp = "^[0-9]{10}$", message = "Telefon numarası 10 haneli olmalıdır")
    String phoneNumber
) {}
