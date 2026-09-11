package com.hankabakc.analyzepanel.auth.repository;

import com.hankabakc.analyzepanel.auth.entity.OtpCode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * OtpCodeRepository: OTP kodlarına ait veritabanı erişim arayüzüydü.
 * T-056: SMS OTP kaldırıldığı için JpaRepository kaldırılmıştır (SİLME YASAK kuralı).
 */
@Deprecated
public interface OtpCodeRepository {

    default OtpCode save(OtpCode code) { return code; }
    default Optional<OtpCode> findById(UUID id) { return Optional.empty(); }
    default void deleteAll() {}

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
     * T-014: Belirli bir telefon numarasına ait en son başarıyla doğrulanmış OTP kaydını getirir.
     */
    Optional<OtpCode> findTopByPhoneNumberAndVerifiedTrueOrderByCreatedAtDesc(String phoneNumber);

    /**
     * T-014: Belirli bir tarihten (örn. son doğrulama veya son 1 saat) sonra bu numaraya üretilmiş
     * ve karşılıksız kalmış (is_verified = false) toplam OTP kodu sayısını hesaplar.
     */
    long countByPhoneNumberAndVerifiedFalseAndCreatedAtAfter(String phoneNumber, LocalDateTime after);
}
