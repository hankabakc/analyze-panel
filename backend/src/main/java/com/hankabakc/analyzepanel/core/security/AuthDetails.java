package com.hankabakc.analyzepanel.core.security;

import java.io.Serializable;

/**
 * AuthDetails: Güvenlik bağlamında (Authentication details) HTTP istek detaylarının yanı sıra
 * oturumun açıldığı kimlik doğrulama kanalını (channel: "otp" veya "pwd") taşır (T-041B / S-018).
 */
public record AuthDetails(
        Object webDetails,
        String channel
) implements Serializable {
    public AuthDetails {
        if (channel == null || channel.isBlank()) {
            channel = "pwd";
        }
    }
}
