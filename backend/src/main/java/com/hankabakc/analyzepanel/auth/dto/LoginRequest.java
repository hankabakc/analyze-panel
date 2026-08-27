package com.hankabakc.analyzepanel.auth.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * LoginRequest: E-posta ve şifre ile oturum açma istek parametrelerini temsil eden değişmez (record) DTO'dur.
 * 
 * <p>Mühendislik Standartları:</p>
 * <ul>
 *   <li>T-009 / K1: Telefonu olmayan öğrencilerin e-posta + şifre ile giriş yapabilmesini sağlar.</li>
 *   <li>ENG-11 §1.2: Giriş hatalarında ayrıştırıcı olmayan tek hata mesajı dönülür.</li>
 * </ul>
 */
public record LoginRequest(
        @NotBlank(message = "E-posta alanı boş bırakılamaz.")
        String email,

        @NotBlank(message = "Şifre alanı boş bırakılamaz.")
        String password,

        boolean rememberMe
) {
}
