package com.hankabakc.analyzepanel.auth.service;

import com.hankabakc.analyzepanel.auth.dto.RegisterRequest;
import com.hankabakc.analyzepanel.auth.dto.UserDto;
import com.hankabakc.analyzepanel.auth.entity.AppUser;
import com.hankabakc.analyzepanel.auth.entity.BlacklistedToken;
import com.hankabakc.analyzepanel.auth.entity.OtpCode;
import com.hankabakc.analyzepanel.auth.enums.UserStatus;
import com.hankabakc.analyzepanel.auth.repository.AppUserRepository;
import com.hankabakc.analyzepanel.auth.repository.BlacklistedTokenRepository;
import com.hankabakc.analyzepanel.auth.repository.OtpCodeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * AuthService: Kimlik doğrulama, tek akışlı telefon + SMS OTP ile giriş ve kayıt
 * süreçlerini yöneten merkezi servis sınıfıdır.
 * 
 * <p>Mühendislik Kuralları Standartları:</p>
 * <ul>
 *   <li>ENG-11 §1.2: Kullanıcı sayımı (User Enumeration) engellenir; kod isteme, doğrulama ve kayıt
 *       hatalarında kullanıcı varlığı ele verilmez.</li>
 *   <li>ENG-11 §1.3: Kaba kuvvet koruması; kod başına 3 hatalı deneme ve kayıtlı kullanıcı için
 *       5 hatalı denemede 15 dakikalık hesap kilidi uygulanır.</li>
 *   <li>ENG-11 §2.5 & ENG-03 §3.3: Üretilen OTP kodları loglara veya hata mesajlarına sızdırılmaz.</li>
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
     * sendOtp: Telefon numarasına tek kullanımlık SMS OTP kodu gönderir.
     * Numaranın sistemde kayıtlı olup olmadığı kontrol edilmez (Kullanıcı Sayımı Önleme - ENG-11 §1.2).
     * DoS ve spam saldırılarına karşı 60 saniyelik cooldown uygulanır.
     *
     * @param phoneNumber Doğrulama kodunun gönderileceği telefon numarası
     */
    public void sendOtp(String phoneNumber) {
        // Son 60 saniyede gönderilmiş aktif bir kod var mı kontrol et (Cooldown)
        otpCodeRepository.findTopByPhoneNumberAndUsedFalseOrderByCreatedAtDesc(phoneNumber).ifPresent(lastOtp -> {
            if (lastOtp.getCreatedAt().plusSeconds(60).isAfter(LocalDateTime.now())) {
                throw new RuntimeException("Yeni bir kod istemek için lütfen 60 saniye bekleyin.");
            }
        });

        otpService.createAndSendOtp(phoneNumber);
    }

    /**
     * verifyOtp: Tek akışın 2. adımıdır. Girilen OTP kodunu doğrular.
     * Kullanıcı kayıtlı ise giriş yapar, token'ları üretir ve kodu tüketir.
     * Kullanıcı kayıtlı değilse kodu tüketmez ve { registered: false } döner; istemci kodu kayıt adımında kullanır.
     *
     * @param phoneNumber Telefon numarası
     * @param code 6 haneli doğrulama kodu
     * @return Doğrulama ve oturum verilerini içeren harita
     */
    @Transactional
    public Map<String, Object> verifyOtp(String phoneNumber, String code) {
        Optional<AppUser> userOpt = userRepository.findByPhoneNumber(phoneNumber);

        if (userOpt.isPresent()) {
            // Kayıtlı kullanıcı: Kodu doğrula ve tüket (markUsed = true)
            validateOtpInternal(phoneNumber, code, true);

            AppUser user = userOpt.get();
            String accessToken = jwtService.generateToken(user.getEmail());
            String refreshToken = refreshTokenService.createRefreshToken(user);
            UserDto userDto = new UserDto(user.getId(), user.getEmail(), user.getFullName(), user.getRole(), user.getStatus());

            return Map.of(
                "registered", true,
                "accessToken", accessToken,
                "refreshToken", refreshToken,
                "user", userDto
            );
        } else {
            // Kayıtsız kullanıcı: Kodu doğrula fakat henüz tüketme (markUsed = false)
            validateOtpInternal(phoneNumber, code, false);

            return Map.of(
                "registered", false
            );
        }
    }

    /**
     * register: Kayıtsız kullanıcının OTP kodu ve profil bilgileriyle hesabını oluşturur.
     * OTP kodunu yeniden doğrular ve bu aşamada tüketir (K2 - Kanıt Temelli Kayıt).
     * 
     * <p>B-1 Güvenlik Düzeltmesi: Kod doğrulaması ilk satırda yapılır; böylece geçersiz kodla
     * gelen isteklerde e-posta veya telefonun kayıtlı olup olmadığı bilgisi ele verilmez (ENG-11 §1.2).</p>
     *
     * @param request Kayıt istek parametreleri (email, phoneNumber, fullName, code, role)
     * @return Oluşturulan kullanıcı ve oturum token bilgileri
     */
    @Transactional
    public Map<String, Object> register(RegisterRequest request) {
        // 1. Kodu önce doğrula ve tüket (Kanıt olmadan hesap varlığı sorgulanamaz - ENG-11 §1.2 / K2)
        validateOtpInternal(request.phoneNumber(), request.code(), true);

        // 2. Kod doğrulandıktan sonra benzersizlik kontrolleri
        if (userRepository.findByEmail(request.email()).isPresent()) {
            throw new RuntimeException("Bu e-posta adresi zaten kullanılıyor.");
        }

        if (userRepository.findByPhoneNumber(request.phoneNumber()).isPresent()) {
            throw new RuntimeException("Bu telefon numarası zaten sisteme kayıtlı.");
        }

        AppUser user = new AppUser(
            UUID.randomUUID(),
            request.email(),
            request.phoneNumber(),
            request.fullName(),
            request.role(),
            UserStatus.PENDING
        );

        // saveAndFlush: RefreshToken kaydının foreign key tutarlılığı için hemen yazılır
        userRepository.saveAndFlush(user);

        String accessToken = jwtService.generateToken(user.getEmail());
        String refreshToken = refreshTokenService.createRefreshToken(user);
        UserDto userDto = new UserDto(user.getId(), user.getEmail(), user.getFullName(), user.getRole(), user.getStatus());

        return Map.of(
            "registered", true,
            "accessToken", accessToken,
            "refreshToken", refreshToken,
            "user", userDto
        );
    }

    /**
     * validateOtpInternal: OTP kodunun doğruluğunu, geçerlilik süresini ve kaba kuvvet denemelerini
     * yöneten tek ve merkezi yardımcı metottur.
     *
     * @param phoneNumber Telefon numarası
     * @param code 6 haneli OTP kodu
     * @param markUsed Doğrulama başarılı olduğunda kodun tüketilmiş olarak işaretlenip işaretlenmeyeceği
     * @return Doğrulanmış OtpCode nesnesi
     */
    private OtpCode validateOtpInternal(String phoneNumber, String code, boolean markUsed) {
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
            int currentAttempts = otp.getAttempts() + 1;
            otp.setAttempts(currentAttempts);

            if (currentAttempts >= 3) {
                otp.setUsed(true); // Kod başına 3 hatalı denemede kod iptal edilir
            }

            otpCodeRepository.save(otp);
            // Yalnızca aktif bir kod varken yanlış girildiğinde kullanıcının sayacı artırılır (B-2)
            handleFailedLoginAttempt(userOpt);

            throw new RuntimeException("Geçersiz veya süresi dolmuş kod.");
        }

        // 5. Başarılı Kod Doğrulaması
        if (markUsed) {
            otp.setUsed(true);
            otpCodeRepository.save(otp);
        }

        // Kayıtlı kullanıcının başarısız deneme sayaçlarını sıfırla
        if (userOpt.isPresent()) {
            AppUser user = userOpt.get();
            if (user.getFailedLoginAttempts() > 0 || user.getLockTime() != null) {
                user.setFailedLoginAttempts(0);
                user.setLockTime(null);
                userRepository.save(user);
            }
        }

        return otp;
    }

    /**
     * handleFailedLoginAttempt: Kayıtlı kullanıcının hatalı giriş denemelerini takip eder
     * ve 5 hatalı denemede hesabı 15 dakika kilitler (ENG-11 §1.3).
     */
    private void handleFailedLoginAttempt(Optional<AppUser> userOpt) {
        if (userOpt.isPresent()) {
            AppUser user = userOpt.get();
            int attempts = user.getFailedLoginAttempts() + 1;
            user.setFailedLoginAttempts(attempts);

            if (attempts >= 5) {
                user.setLockTime(LocalDateTime.now());
            }

            userRepository.save(user);
        }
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
