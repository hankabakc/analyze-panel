package com.hankabakc.analyzepanel.auth.dto;

/**
 * OtpVerifyResponse: OTP doğrulama sonucu dönen yanıt nesnesi.
 * Kayıtlı kullanıcı ise registered: true ve user döner.
 * Kayıtlı değilse registered: false ve user null döner (çerez de yazılmaz).
 */
public record OtpVerifyResponse(
    boolean registered,
    UserDto user
) {}
