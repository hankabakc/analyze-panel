package com.hankabakc.analyzepanel.auth.repository;

import com.hankabakc.analyzepanel.auth.entity.OtpCode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * OtpCodeRepository: OTP kodlarına ait veritabanı erişim arayüzü.
 */
public interface OtpCodeRepository extends JpaRepository<OtpCode, UUID> {

    /**
     * Doğrulama için henüz kullanılmamış ve iptal edilmemiş en son OTP kodunu getirir.
     */
    Optional<OtpCode> findTopByPhoneNumberAndUsedFalseOrderByCreatedAtDesc(String phoneNumber);

    /**
     * T-008 / K3 (Cooldown Denetimi): İptal edilmiş (used=true) veya edilmemiş fark etmeksizin
     * bu numaraya üretilmiş en son OTP kaydını getirir.
     */
    Optional<OtpCode> findTopByPhoneNumberOrderByCreatedAtDesc(String phoneNumber);

    /**
     * T-008 / K2 (Kademeli Gecikme): Belirli bir tarihten (örn. son 1 saat) sonra bu numaraya
     * üretilmiş toplam OTP kodu sayısını hesaplar.
     */
    long countByPhoneNumberAndCreatedAtAfter(String phoneNumber, LocalDateTime after);
}
