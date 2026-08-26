package com.hankabakc.analyzepanel.auth.service;

import com.hankabakc.analyzepanel.auth.entity.OtpCode;
import com.hankabakc.analyzepanel.auth.repository.AppUserRepository;
import com.hankabakc.analyzepanel.auth.repository.OtpCodeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * OtpService: OTP kodlarının üretim, gönderim ve kaba kuvvet başarısız deneme
 * kayıtlarını yöneten servis sınıfıdır.
 * 
 * <p>Mühendislik Standartları:</p>
 * <ul>
 *   <li>OWASP 2026: Kriptografik rastgelelik için SecureRandom zorunludur.</li>
 *   <li>ENG-11 §1.3 & ENG-08 §4: Başarısız deneme sayaçları ana işlem rollback olsa bile
 *       bağımsız bir transaction (REQUIRES_NEW) ile veritabanına committed edilir (B-5 Çözümü).</li>
 * </ul>
 */
@Service
public class OtpService {

    private final OtpCodeRepository otpCodeRepository;
    private final AppUserRepository userRepository;
    private final SmsService smsService;
    private final SecureRandom secureRandom = new SecureRandom();

    public OtpService(OtpCodeRepository otpCodeRepository,
                      AppUserRepository userRepository,
                      SmsService smsService) {
        this.otpCodeRepository = otpCodeRepository;
        this.userRepository = userRepository;
        this.smsService = smsService;
    }

    @Transactional
    public void createAndSendOtp(String phoneNumber) {
        // 6 haneli, tahmin edilemez güvenli kod üretimi (100.000 - 999.999 arası)
        int codeInt = 100000 + secureRandom.nextInt(900000);
        String code = String.valueOf(codeInt);
        
        // 5 dakika geçerlilik süresi
        LocalDateTime expiryDate = LocalDateTime.now().plusMinutes(5);

        OtpCode otpCode = new OtpCode(
            UUID.randomUUID(),
            phoneNumber,
            code,
            expiryDate
        );

        otpCodeRepository.save(otpCode);

        /* Mock SMS servisi üzerinden "gönderim" */
        String message = "ANALYZEPANEL giriş kodunuz: " + code;
        smsService.sendSms(phoneNumber, message);
    }

    /**
     * recordFailedAttempt: Hatalı kod girişlerinde kodun ve kullanıcının kaba kuvvet sayaçlarını
     * ana işlemden bağımsız, yeni bir transaction içinde günceller (ENG-11 §1.3 / B-5).
     * 
     * <p>Bu metodun çağrıldığı üst metot RuntimeException fırlatarak rollback olsa dahi,
     * REQUIRES_NEW sayesinde buradaki sayaç artışları veritabanında kalıcı (committed) kalır.</p>
     *
     * @param otpId Hatalı girilen OTP kodunun ID'si (varsa)
     * @param userId Doğrulamayı deneyen kayıtlı kullanıcının ID'si (varsa)
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordFailedAttempt(UUID otpId, UUID userId) {
        if (otpId != null) {
            otpCodeRepository.findById(otpId).ifPresent(otp -> {
                int currentAttempts = otp.getAttempts() + 1;
                otp.setAttempts(currentAttempts);
                if (currentAttempts >= 3) {
                    otp.setUsed(true); // 3 hatalı denemede kod iptal edilir
                }
                otpCodeRepository.save(otp);
            });
        }

        if (userId != null) {
            userRepository.findById(userId).ifPresent(user -> {
                int attempts = user.getFailedLoginAttempts() + 1;
                user.setFailedLoginAttempts(attempts);
                if (attempts >= 5) {
                    user.setLockTime(LocalDateTime.now()); // 5 hatalı denemede 15 dk kilitlenir
                }
                userRepository.save(user);
            });
        }
    }
}
