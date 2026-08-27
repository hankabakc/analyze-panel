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

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;

/**
 * AuthService: Kimlik doğrulama, telefon + SMS OTP tek akışını ve oturum yönetimini sağlar.
 * T-005 gereğince açık kayıt kaldırılmış olup tüm girişler kayıtlı kullanıcılar için OTP ile sağlanır.
 * 
 * <p>Güvenlik İlkeleri:</p>
 * <ul>
 *   <li>1. Şifresiz Mimari: Sistemde hiçbir şifre tutulmaz ve işlenmez (T-001).</li>
 *   <li>2. Kullanıcı Sayımı Koruması (ENG-11 §1.2): Kod isteme adımında numaranın kayıtlı olup olmadığı sızdırılmaz.</li>
 *   <li>3. Kaba Kuvvet Koruması (ENG-11 §1.3): Kod başına 3, kullanıcı başına 5 hatalı denemede kilit.</li>
 *   <li>4. Anti-Forensics: Çıkışta token'lar karalisteye alınır.</li>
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
     * 
     * @param phoneNumber Doğrulama kodunun gönderileceği telefon numarası
     */
    public void sendOtp(String phoneNumber) {
        // Son 60 saniye içinde gönderilmiş aktif bir kod var mı kontrolü (Hız Sınırı / Cooldown)
        otpCodeRepository.findTopByPhoneNumberAndUsedFalseOrderByCreatedAtDesc(phoneNumber).ifPresent(lastOtp -> {
            if (lastOtp.getCreatedAt().plusSeconds(60).isAfter(LocalDateTime.now())) {
                throw new RuntimeException("Yeni bir kod istemek için lütfen 60 saniye bekleyin.");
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
        Optional<AppUser> userOpt = userRepository.findByPhoneNumber(phoneNumber);

        // 1. Hesap Kilidi Kontrolü (ENG-11 §1.3)
        if (userOpt.isPresent()) {
            AppUser user = userOpt.get();
            if (user.getLockTime() != null) {
                if (user.getLockTime().plusMinutes(15).isAfter(LocalDateTime.now())) {
                    throw new RuntimeException("Çok fazla hatalı deneme. Hesabınız geçici olarak kilitlendi. Lütfen 15 dakika sonra tekrar deneyin.");
                } else {
                    // Kilit süresi dolmuş, temizle
                    user.setLockTime(null);
                    user.setFailedLoginAttempts(0);
                    userRepository.save(user);
                }
            }
        }

        // 2. Aktif ve kullanılmamış en son kodu bul
        Optional<OtpCode> otpOpt = otpCodeRepository.findTopByPhoneNumberAndUsedFalseOrderByCreatedAtDesc(phoneNumber);

        if (otpOpt.isEmpty()) {
            // Kod hiç istenmemişken başarısız deneme sayacı artırılmaz (Saldırganın kod istemeden hesap kilitlemesini önler - B-2)
            throw new RuntimeException("Geçersiz veya süresi dolmuş kod.");
        }

        OtpCode otp = otpOpt.get();

        // 3. Kod Süresi Kontrolü (5 dakika)
        if (otp.getExpiryDate().isBefore(LocalDateTime.now())) {
            // Süresi dolmuş kodda da kullanıcı sayacı artırılmaz
            throw new RuntimeException("Geçersiz veya süresi dolmuş kod.");
        }

        // 4. Kod Eşleşme Kontrolü
        if (!otp.getCode().equals(code)) {
            // B-5: Başarısız deneme sayacı artışı bağımsız transaction (REQUIRES_NEW) ile işlenir
            otpService.recordFailedAttempt(otp.getId(), userOpt.map(AppUser::getId).orElse(null));
            throw new RuntimeException("Geçersiz veya süresi dolmuş kod.");
        }

        // 5. Başarılı Doğrulama: Hatalı giriş sayaçlarını sıfırla ve kodu tüket (K3)
        if (userOpt.isPresent()) {
            AppUser user = userOpt.get();
            if (user.getFailedLoginAttempts() > 0 || user.getLockTime() != null) {
                user.setFailedLoginAttempts(0);
                user.setLockTime(null);
                userRepository.save(user);
            }
        }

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

        if (accessToken != null) {
            try {
                LocalDateTime expiry = jwtService.extractExpirationDateTime(accessToken);
                blacklistedTokenRepository.save(new BlacklistedToken(accessToken, expiry));
            } catch (Exception e) {
                // Token parse edilemiyorsa veya süresi zaten dolmuşsa yok sayılır
            }
        }
    }
}
