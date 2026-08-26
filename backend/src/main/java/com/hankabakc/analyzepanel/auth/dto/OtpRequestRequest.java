package com.hankabakc.analyzepanel.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * OtpRequestRequest: OTP talep isteği için veri transfer nesnesi (DTO).
 * OWASP 2026: Telefon numarası boyut ve boşluk doğrulaması içerir.
 */
public record OtpRequestRequest(
    @NotBlank(message = "Telefon numarası boş bırakılamaz")
    @Size(min = 10, max = 15, message = "Geçerli bir telefon numarası giriniz")
    String phoneNumber
) {}
