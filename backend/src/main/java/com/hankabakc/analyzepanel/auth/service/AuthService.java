package com.hankabakc.analyzepanel.auth.service;

import com.hankabakc.analyzepanel.auth.dto.UserDto;
import com.hankabakc.analyzepanel.auth.entity.AppUser;
import com.hankabakc.analyzepanel.auth.entity.BlacklistedToken;
import com.hankabakc.analyzepanel.auth.entity.OtpCode;
import com.hankabakc.analyzepanel.auth.repository.AppUserRepository;
import com.hankabakc.analyzepanel.auth.repository.BlacklistedTokenRepository;
import com.hankabakc.analyzepanel.auth.repository.OtpCodeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;

/**
 * AuthService: Kimlik doğrulama, SMS OTP yaşam döngüsü, oturum açma ve güvenli çıkış
 * süreçlerini yöneten temel iş mantığı servisidir.
 * 
 * <p>Mühendislik Standartları:</p>
 * <ul>
 *   <li>ENG-11 §1.2: Kullanıcı sayımı (User Enumeration) tamamen engellenmiştir.</li>
 *   <li>T-008: Hesap kilidi (lock_time) kaldırılmış; yerine telefon numarası bazlı kademeli gecikme
 *       (Exponential Backoff: 60sn -> 3dk -> 10dk) ve iptal edilen kodları da kapsayan K3 cooldown
 *       denetimi kurulmuştur.</li>
 *   <li>T-005 & T-007: Açık kayıt kapatılmış, "beni hatırla" ile 30 günlük oturum desteği sağlanmıştır.</li>
 * </ul>
 */
@Service
public class AuthService {

    private final AppUserRepository userRepository;
    private final OtpCodeRepository otpCodeRepository;
    private final OtpService otpService;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final BlacklistedTokenRepository blacklistedTokenRepository;

    public AuthService(AppUserRepository userRepository,
                       OtpCodeRepository otpCodeRepository,
                       OtpService otpService,
                       JwtService jwtService,
                       RefreshTokenService refreshTokenService,
                       BlacklistedTokenRepository blacklistedTokenRepository) {
        this.userRepository = userRepository;
        this.otpCodeRepository = otpCodeRepository;
        this.otpService = otpService;
        this.jwtService = jwtService;
        this.refreshTokenService = refreshTokenService;
        this.blacklistedTokenRepository = blacklistedTokenRepository;
    }

    /**
     * sendOtp: Belirtilen telefon numarasına tek kullanımlık SMS doğrulama kodu üretir ve gönderir.
     * ENG-11 §1.2: Numaranın sistemde kayıtlı olup olmamasından bağımsız olarak aynı işlem yürütülür.
     * T-008 / K1, K2, K3, K5: Telefon numarası bazlı kademeli gecikme ve kalan süre bilgilendirmesi.
     * 
     * @param phoneNumber Doğrulama kodunun gönderileceği telefon numarası
     */
    public void sendOtp(String phoneNumber) {
        // 1. Son 1 saatte bu numaraya üretilmiş kod sayısını sorgula (K2 - Kademeli Gecikme)
        long countLastHour = otpCodeRepository.countByPhoneNumberAndCreatedAtAfter(
                phoneNumber, 
                LocalDateTime.now().minusHours(1)
        );

        // 2. Kademeli gecikme eşiğini belirle (1-2 kod: 60sn, 3-5 kod: 3dk, 6+ kod: 10dk)
        int requiredSeconds;
        if (countLastHour <= 2) {
            requiredSeconds = 60;
        } else if (countLastHour <= 5) {
            requiredSeconds = 180; // 3 dakika
        } else {
            requiredSeconds = 600; // 10 dakika
        }

        // 3. Bu numaraya ait en son üretilen kodu bul (K3: used durumuna bakılmaksızın!)
        otpCodeRepository.findTopByPhoneNumberOrderByCreatedAtDesc(phoneNumber).ifPresent(lastOtp -> {
            long secondsPassed = Duration.between(lastOtp.getCreatedAt(), LocalDateTime.now()).getSeconds();
            if (secondsPassed < requiredSeconds) {
                long remainingSeconds = requiredSeconds - secondsPassed;
                String timeMessage = remainingSeconds <= 60 
                        ? remainingSeconds + " saniye" 
                        : ((remainingSeconds + 59) / 60) + " dakika";
                throw new RuntimeException("Yeni bir kod istemek için lütfen " + timeMessage + " bekleyin.");
            }
        });

        otpService.createAndSendOtp(phoneNumber);
    }

    /**
     * verifyOtp: Girilen 6 haneli kodu doğrular ve kodu tüketir (T-005 / K3).
     * Numara sistemde kayıtlıysa oturum token'ları üretir (registered: true);
     * değilse kapalı sistem gereği çerezsiz durum döner (registered: false).
     *
     * @param phoneNumber Telefon numarası
     * @param code 6 haneli doğrulama kodu
     * @param rememberMe Beni hatırla (30 gün) seçimi
     * @return Doğrulama ve oturum verilerini içeren harita
     */
    @Transactional
    public Map<String, Object> verifyOtp(String phoneNumber, String code, boolean rememberMe) {
        // 1. Kodu doğrula ve tüket (K3: başarılı doğrulama kodu her zaman tüketir)
        validateOtpInternal(phoneNumber, code);

        // 2. Kullanıcı kayıtlılık kontrolü
        Optional<AppUser> userOpt = userRepository.findByPhoneNumber(phoneNumber);

        if (userOpt.isPresent()) {
            AppUser user = userOpt.get();
            String accessToken = jwtService.generateToken(user.getEmail());
            String refreshToken = refreshTokenService.createRefreshToken(user, rememberMe);
            UserDto userDto = new UserDto(user.getId(), user.getEmail(), user.getFullName(), user.getRole(), user.getStatus(), user.getStudentClass());

            return Map.of(
                "registered", true,
                "accessToken", accessToken,
                "refreshToken", refreshToken,
                "rememberMe", rememberMe,
                "user", userDto
            );
        } else {
            // Kayıtsız numara: kod tüketildi, çerez yazılmaz, kapalı sistem (K2)
            return Map.of(
                "registered", false
            );
        }
    }

    /**
     * Geriye dönük uyumluluk için varsayılan rememberMe = false ile doğrulama yapar.
     */
    @Transactional
    public Map<String, Object> verifyOtp(String phoneNumber, String code) {
        return verifyOtp(phoneNumber, code, false);
    }

    /**
     * validateOtpInternal: OTP kodunun doğruluğunu, geçerlilik süresini ve kaba kuvvet denemelerini
     * yöneten tek ve merkezi yardımcı metottur.
     * 
     * <p>B-5 Koruması: Kod uyuşmazlığında sayaç artışı OtpService.recordFailedAttempt üzerinden
     * REQUIRES_NEW bağımsız transaction ile yapılır; ana işlemin RuntimeException ile rollback olması
     * sayaç artışlarını sıfırlayamaz.</p>
     *
     * @param phoneNumber Telefon numarası
     * @param code 6 haneli OTP kodu
     * @return Doğrulanmış ve tüketilmiş OtpCode nesnesi
     */
    private OtpCode validateOtpInternal(String phoneNumber, String code) {
        // 1. Aktif ve kullanılmamış en son kodu bul
        Optional<OtpCode> otpOpt = otpCodeRepository.findTopByPhoneNumberAndUsedFalseOrderByCreatedAtDesc(phoneNumber);

        if (otpOpt.isEmpty()) {
            throw new RuntimeException("Geçersiz veya süresi dolmuş kod.");
        }

        OtpCode otp = otpOpt.get();

        // 2. Kod Süresi Kontrolü (5 dakika)
        if (otp.getExpiryDate().isBefore(LocalDateTime.now())) {
            throw new RuntimeException("Geçersiz veya süresi dolmuş kod.");
        }

        // 3. Kod Eşleşme Kontrolü
        if (!otp.getCode().equals(code)) {
            // B-5: Başarısız deneme sayacı artışı bağımsız transaction (REQUIRES_NEW) ile işlenir (3 denemede iptal)
            otpService.recordFailedAttempt(otp.getId());
            throw new RuntimeException("Geçersiz veya süresi dolmuş kod.");
        }

        // 4. Başarılı Doğrulama: Kodu tüket (K3)
        otp.setUsed(true);
        otpCodeRepository.save(otp);

        return otp;
    }

    /**
     * logout: Kullanıcının oturumunu tam güvenli olarak kapatır.
     * Refresh token'ı siler ve mevcut Access token'ı kara listeye alır.
     */
    @Transactional
    public void logout(String accessToken, String refreshToken) {
        if (refreshToken != null) {
            refreshTokenService.findByToken(refreshToken).ifPresent(token -> {
                refreshTokenService.deleteByUserId(token.getUser());
            });
        }

        if (accessToken != null && !accessToken.isBlank()) {
            LocalDateTime expiry = jwtService.extractExpirationDateTime(accessToken);
            BlacklistedToken blacklistedToken = new BlacklistedToken(accessToken, expiry);
            blacklistedTokenRepository.save(blacklistedToken);
        }
    }
}
