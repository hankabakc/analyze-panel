package com.hankabakc.analyzepanel.membership.dto;

import com.hankabakc.analyzepanel.auth.dto.UserDto;

/**
 * ResetPasswordResponse: Yöneticinin kullanıcı şifresini sıfırlaması sonucu dönen özel DTO nesnesidir (T-013).
 * 
 * <p>Mühendislik ve Güvenlik Standartları:</p>
 * <ul>
 *   <li>Üretilen geçici yeni şifre (generatedPassword) yalnızca sıfırlama anında tek seferlik
 *       bu DTO ile yöneticinin istemcisine iletilir; UserDto içine konulmaz, veritabanında düz metin tutulmaz ve loglanmaz.</li>
 *   <li>Kullanıcının mustChangePassword bayrağı true olarak güncellenir.</li>
 * </ul>
 */
public record ResetPasswordResponse(
        UserDto user,
        String generatedPassword
) {
}
