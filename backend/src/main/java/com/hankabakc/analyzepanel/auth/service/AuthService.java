package com.hankabakc.analyzepanel.auth.service;

import com.hankabakc.analyzepanel.auth.dto.ChangePasswordRequest;
import com.hankabakc.analyzepanel.auth.dto.LoginRequest;
import com.hankabakc.analyzepanel.auth.dto.UserDto;
import com.hankabakc.analyzepanel.auth.entity.AppUser;
import com.hankabakc.analyzepanel.auth.entity.BlacklistedToken;
import com.hankabakc.analyzepanel.auth.entity.OtpCode;
import com.hankabakc.analyzepanel.auth.enums.UserStatus;
import com.hankabakc.analyzepanel.auth.repository.AppUserRepository;
import com.hankabakc.analyzepanel.auth.repository.BlacklistedTokenRepository;
import com.hankabakc.analyzepanel.auth.repository.OtpCodeRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;

/**
 * AuthService: Kimlik doğrulama, SMS OTP yaşam döngüsü, e-posta + şifre girişi,
 * şifre değişikliği ve güvenli çıkış süreçlerini yöneten temel iş mantığı servisidir.
 * 
 * <p>Mühendislik Standartları:</p>
 * <ul>
 *   <li>ENG-11 §1.2 & T-009B / K1 (B-19): Sabit sahte BCrypt hash'i (DUMMY_BCRYPT_HASH) kullanılarak
 *       var olan ve olmayan kullanıcıların yanıt süreleri eşitlenmiş, zamanlama saldırıları (Timing Attack) önlenmiştir.</li>
 *   <li>T-009B / K2, K3 (B-20): validateUserActiveStatus metodu ile hem şifreli hem OTP girişlerinde hesap durumu
 *       ortak olarak denetlenir; aktif olmayan hesaplar 403 Forbidden ile reddedilir.</li>
 *   <li>T-009 / K1, K2: E-posta ve BCrypt cost 12 şifre ile giriş desteği kurulmuştur.</li>
 *   <li>T-009 / K3: Şifre değişiminde mock-önce sızıntı denetimi yapılır.</li>
 *   <li>T-009 / K5 & ENG-11 §2.4: Şifre değiştiğinde eski refresh token'lar silinir ve must_change_password sıfırlanır.</li>
 *   <li>T-008: Hesap kilidi (lock_time) yerine telefon bazlı kademeli gecikme ve K3 cooldown denetimi.</li>
 *   <li>T-041B & S-018: OTP kanalıyla (ch="otp") oturum açmış kullanıcıların mevcut şifre girmeden yeni şifre belirleyebilmesi.</li>
 *   <li>T-041C / B-75 (Kabul Edilen Güvenlik Ödüncü / S-018): OTP oturumunun (token/cihaz) çalınması durumunda saldırganın
 *       eski şifreyi bilmeden yeni şifre koyarak hesabı devralabilmesi (Account Takeover) riski bilinçli bir ödünç olarak
 *       kabul edilmiştir. Daraltma ve süre sınırlaması S-019 ürün kararına bırakılmıştır.</li>
 * </ul>
 */
@Service
public class AuthService {

    // B-19 & K1: Zamanlama saldırılarını (Timing Attack) önlemek için kullanılan biçimsel olarak geçerli sahte BCrypt cost 12 hash'i
    private static final String DUMMY_BCRYPT_HASH = "$2a$12$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

    private final AppUserRepository userRepository;
    private final com.hankabakc.analyzepanel.membership.service.ActivityService activityService;
    private final OtpCodeRepository otpCodeRepository;
    private final OtpService otpService;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final BlacklistedTokenRepository blacklistedTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordBreachChecker passwordBreachChecker;
    private final com.hankabakc.analyzepanel.core.security.SecurityUtils securityUtils;
    private final com.hankabakc.analyzepanel.core.audit.repository.AuditLogRepository auditLogRepository;

    public AuthService(AppUserRepository userRepository,
                       OtpCodeRepository otpCodeRepository,
                       OtpService otpService,
                       JwtService jwtService,
                       RefreshTokenService refreshTokenService,
                       BlacklistedTokenRepository blacklistedTokenRepository,
                       PasswordEncoder passwordEncoder,
                       PasswordBreachChecker passwordBreachChecker,
                       com.hankabakc.analyzepanel.membership.service.ActivityService activityService,
                       com.hankabakc.analyzepanel.core.security.SecurityUtils securityUtils,
                       com.hankabakc.analyzepanel.core.audit.repository.AuditLogRepository auditLogRepository) {
        this.userRepository = userRepository;
        this.otpCodeRepository = otpCodeRepository;
        this.otpService = otpService;
        this.jwtService = jwtService;
        this.refreshTokenService = refreshTokenService;
        this.blacklistedTokenRepository = blacklistedTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.passwordBreachChecker = passwordBreachChecker;
        this.activityService = activityService;
        this.securityUtils = securityUtils;
        this.auditLogRepository = auditLogRepository;
    }

    /**
     * login: E-posta ve şifre ile güvenli oturum açma işlemini yürütür (T-009 / K1).
     * ENG-11 §1.2 & T-009B / K1 (B-19): Kullanıcı bulunamasa veya şifresi null olsa dahi
     * sahte hash üzerinden passwordEncoder.matches çalıştırılarak süre farkı (Timing Attack) sıfırlanır.
     *
     * @param request E-posta, şifre ve beni hatırla verilerini içeren LoginRequest
     * @return Oturum token'ları ve UserDto verilerini içeren harita
     */
    @Transactional
    public Map<String, Object> login(LoginRequest request) {
        Optional<AppUser> userOpt = userRepository.findByEmail(request.email());

        // K1 & ENG-11 §1.2: Zamanlama saldırısını (Timing Attack) önlemek için kullanıcı olmasa da
        // veya şifresi null olsa da BCrypt hash karşılaştırması sahte bir hash üzerinden mutlak çalıştırılır.
        boolean userExistsWithPassword = userOpt.isPresent() && userOpt.get().getPassword() != null;
        String hashToCompare = userExistsWithPassword ? userOpt.get().getPassword() : DUMMY_BCRYPT_HASH;
        boolean matches = passwordEncoder.matches(request.password(), hashToCompare);

        if (!userExistsWithPassword || !matches) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "E-posta veya şifre hatalı.");
        }

        AppUser user = userOpt.get();

        // K2, K3: Ortak hesap durumu denetimi
        validateUserActiveStatus(user);

        activityService.recordLogin(user.getId()); // T-037: aktiflik kaydı (hatası girişi düşürmez)

        // T-041B: E-posta+şifre kanalı için ch="pwd" ve refresh token channel="pwd"
        String accessToken = jwtService.generateToken(user.getEmail(), "pwd");
        String refreshToken = refreshTokenService.createRefreshToken(user, request.isRememberMe(), "pwd");
        UserDto userDto = new UserDto(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getRole(),
                user.getStatus(),
                user.getGrade(),
                user.isMustChangePassword(),
                !user.isMustChangePassword()
        );

        return Map.of(
                "accessToken", accessToken,
                "refreshToken", refreshToken,
                "rememberMe", request.isRememberMe(),
                "user", userDto
        );
    }

    /**
     * changePassword: Oturum açmış kullanıcının şifresini güvenle değiştirmesini sağlar (T-009 / K2, K3, K5).
     * ENG-11 §2.4: Şifre değiştiğinde kullanıcının mevcut tüm refresh token'ları iptal edilir ve yeni token verilir.
     * T-041B / S-018: OTP kanalıyla (ch="otp") oturum açmış kullanıcı mevcut şifresini bilmeden yeni şifre belirleyebilir.
     *
     * @param email Oturumdaki kullanıcının e-postası
     * @param request Mevcut ve yeni şifre DTO'su
     * @return Yeni oturum verilerini içeren harita
     */
    @Transactional
    public Map<String, Object> changePassword(String email, ChangePasswordRequest request) {
        AppUser user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Kullanıcı bulunamadı."));

        // T-041B / S-018: Oturum kanalı denetimi (APP-01 §2.1)
        // T-041C / B-73: Bağımlılıklar zorunludur, test koruma koşulu (null-check) kaldırılmıştır
        String channel = securityUtils.getCurrentLoginChannel();
        boolean isOtpChannel = "otp".equals(channel);

        // T-015: Mevcut şifre kontrolü yalnızca mustChangePassword = false olan normal kullanıcılar için zorunludur.
        // mustChangePassword = true olan ilk girişli kullanıcı şifresini saniyeler önce yazmıştır; tekrar sorulmaz (APP-01 §2.1).
        // T-041B: SMS OTP ile giriş yapmış kullanıcı (ch = "otp") için mevcut şifre sorulmaz (S-018).
        if (user.getPassword() != null && !user.isMustChangePassword() && !isOtpChannel) {
            if (request.currentPassword() == null || !passwordEncoder.matches(request.currentPassword(), user.getPassword())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mevcut şifre hatalı.");
            }
        }

        // T-015 / ENG-11 §1.1: Yeni şifre eski/geçici şifre ile aynı olamaz (Hash üzerinden denetlenir)
        if (user.getPassword() != null && passwordEncoder.matches(request.newPassword(), user.getPassword())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Yeni şifreniz mevcut şifrenizle aynı olamaz.");
        }

        // K3: Sızıntı kontrolü
        if (passwordBreachChecker.isBreached(request.newPassword())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bu şifre daha önce sızdırılmış veri tabanlarında bulundu. Lütfen farklı ve güvenli bir şifre seçin.");
        }

        // Şifreyi BCrypt cost 12 ile hash'le ve kaydet
        user.setPassword(passwordEncoder.encode(request.newPassword()));
        user.setMustChangePassword(false);
        user.setCredentialsInvalidatedAt(java.time.Instant.now());
        userRepository.save(user);

        // T-041B: Kanal atlamasıyla yapılan şifre değişikliği audit_logs tablosuna açıkça kaydedilir
        // T-041C / B-73: auditLogRepository zorunlu bağımlılıktır; sessizce denetim izsiz geçiş riski önlenmiştir
        // T-042: Denetim kaydında düz metin e-posta yerine user_id UUID yazılır
        if (isOtpChannel) {
            auditLogRepository.save(new com.hankabakc.analyzepanel.core.audit.entity.AuditLog(
                    "PASSWORD_CHANGE_VIA_OTP",
                    user.getId(),
                    null,
                    getClientIp(),
                    "OTP kanalı ile şifre sıfırlandı/belirlendi"
            ));
        }

        // ENG-11 §2.4: Şifre değiştiğinde tüm refresh token'lar silinir (aile iptali)
        refreshTokenService.deleteByUserId(user);

        // Yeni oturum token'ları oluştur (mevcut oturum kanalını korur)
        String accessToken = jwtService.generateToken(user.getEmail(), channel);
        String refreshToken = refreshTokenService.createRefreshToken(user, false, channel);
        UserDto userDto = new UserDto(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getRole(),
                user.getStatus(),
                user.getGrade(),
                user.isMustChangePassword(),
                !isOtpChannel
        );

        return Map.of(
                "accessToken", accessToken,
                "refreshToken", refreshToken,
                "rememberMe", false,
                "user", userDto
        );
    }

    private String getClientIp() {
        try {
            org.springframework.web.context.request.ServletRequestAttributes attrs =
                    (org.springframework.web.context.request.ServletRequestAttributes)
                            org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
            if (attrs != null && attrs.getRequest() != null) {
                return attrs.getRequest().getRemoteAddr();
            }
        } catch (Exception ignored) {
        }
        return "127.0.0.1";
    }

    /**
     * sendOtp: Belirtilen telefon numarasına tek kullanımlık SMS doğrulama kodu üretir ve gönderir.
     * ENG-11 §1.2: Numaranın sistemde kayıtlı olup olmamasından bağımsız olarak aynı işlem yürütülür (Enumeration Önleme).
     * T-014: Kademeli gecikme ölçüsü "karşılıksız kalan kod sayısı"na bağlanmıştır. Başarılı doğrulamadan sonra
     * eşik taban seviyeye (60 sn) döner. Kod yakma ile eşikten kaçış engellenir.
     * Bekletme durumunda 429 Too Many Requests ve Retry-After başlığı döndürülür (ENG-07 §2).
     * T-017: Kod başarıyla gönderildiğinde, bir sonraki isteğin ne kadar sonra kabul edileceği döndürülür.
     * İstemci bu süreyi tahmin etmez; kararı sunucu verir (APP-01 §2.1).
     *
     * @param phoneNumber Doğrulama kodunun gönderileceği telefon numarası
     * @return Bir sonraki kod isteğinin kabul edileceği ana kadar geçmesi gereken saniye
     */
    public int sendOtp(String phoneNumber) {
        LocalDateTime oneHourAgo = LocalDateTime.now().minusHours(1);

        // 1. Bu numaraya ait son 1 saatteki en son başarılı doğrulanmış kodu bul (T-014)
        Optional<OtpCode> lastVerifiedOtpOpt = otpCodeRepository.findTopByPhoneNumberAndVerifiedTrueOrderByCreatedAtDesc(phoneNumber);

        // Başarılı doğrulamadan sonra sayaç sıfırlanır (Cutoff: en son doğrulama zamanı veya son 1 saat)
        LocalDateTime cutoffTime = lastVerifiedOtpOpt
                .map(OtpCode::getCreatedAt)
                .filter(verifiedAt -> verifiedAt.isAfter(oneHourAgo))
                .orElse(oneHourAgo);

        // 2. Cutoff zamanından sonra üretilen ve karşılıksız kalan (is_verified = false) kod sayısını sorgula
        long countUnverified = otpCodeRepository.countByPhoneNumberAndVerifiedFalseAndCreatedAtAfter(
                phoneNumber, 
                cutoffTime
        );

        // 3. Kademeli gecikme eşiğini belirle
        int requiredSeconds = cooldownSecondsFor(countUnverified);

        // 4. Bu numaraya ait en son üretilen kodu bul (used/verified durumuna bakılmaksızın son istek)
        Optional<OtpCode> lastOtpOpt = otpCodeRepository.findTopByPhoneNumberOrderByCreatedAtDesc(phoneNumber);
        if (lastOtpOpt.isPresent()) {
            OtpCode lastOtp = lastOtpOpt.get();
            long secondsPassed = Duration.between(lastOtp.getCreatedAt(), LocalDateTime.now()).getSeconds();
            if (secondsPassed < requiredSeconds) {
                long remainingSeconds = Math.max(1, requiredSeconds - secondsPassed);
                String timeMessage = remainingSeconds <= 60 
                        ? remainingSeconds + " saniye" 
                        : ((remainingSeconds + 59) / 60) + " dakika";

                throw new com.hankabakc.analyzepanel.core.exception.RateLimitExceededException(
                        remainingSeconds,
                        "Yeni bir kod istemek için lütfen " + timeMessage + " bekleyin."
                );
            }
        }

        otpService.createAndSendOtp(phoneNumber);

        // T-017: Yeni üretilen kod da karşılıksızdır; bir sonraki isteğin eşiği bu sayıya göre hesaplanır.
        // Böylece istemci 60 saniyeyi tahmin etmek yerine gerçek süreyi öğrenir.
        return cooldownSecondsFor(countUnverified + 1);
    }

    /**
     * cooldownSecondsFor: Karşılıksız kalan kod sayısına göre kademeli gecikme süresini verir (T-014 / T-017).
     * 0-2 kod: 60 sn · 3-5 kod: 180 sn · 6+ kod: 600 sn.
     *
     * @param unverifiedCount Cutoff zamanından sonra karşılıksız kalan kod sayısı
     * @return İki kod isteği arasında geçmesi gereken saniye
     */
    private int cooldownSecondsFor(long unverifiedCount) {
        if (unverifiedCount <= 2) {
            return 60;
        }
        if (unverifiedCount <= 5) {
            return 180; // 3 dakika
        }
        return 600; // 10 dakika
    }

    /**
     * verifyOtp: Girilen 6 haneli kodu doğrular ve kodu tüketir (T-005 / K3).
     * Numara sistemde kayıtlıysa oturum token'ları üretir (registered: true);
     * değilse kapalı sistem gereği çerezsiz durum döner (registered: false).
     * 
     * <p>T-009B / K2, K3 (B-20): Kullanıcı kayıtlı ise hesap durumunun ACTIVE olup olmadığı denetlenir;
     * aktif olmayan kullanıcılar 403 Forbidden ile reddedilir (T-001 K5'in geri alınması).</p>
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

            // K2, K3: Ortak hesap durumu denetimi (T-001 K5'in geri alınması, B-20)
            validateUserActiveStatus(user);

            activityService.recordLogin(user.getId()); // T-037: aktiflik kaydı (hatası girişi düşürmez)

            // T-041B / S-018: OTP kanalı için ch="otp" ve refresh token channel="otp"
            String accessToken = jwtService.generateToken(user.getEmail(), "otp");
            String refreshToken = refreshTokenService.createRefreshToken(user, rememberMe, "otp");
            UserDto userDto = new UserDto(
                    user.getId(),
                    user.getEmail(),
                    user.getFullName(),
                    user.getRole(),
                    user.getStatus(),
                    user.getGrade(),
                    user.isMustChangePassword(),
                    false // T-041B: OTP kanalında mevcut şifre zorunlu değildir
            );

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
     * validateUserActiveStatus: Kullanıcının hesap durumunun ACTIVE olup olmadığını denetler (K2, K3 / ENG-12 §6).
     * Hem e-posta + şifre hem de SMS OTP giriş kanalları bu ortak metodu kullanır.
     *
     * @param user Denetlenecek kullanıcı
     */
    private void validateUserActiveStatus(AppUser user) {
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Hesabınız aktif değil.");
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
            otpService.recordFailedAttempt(otp.getId());
            throw new RuntimeException("Geçersiz veya süresi dolmuş kod.");
        }

        // 4. Başarılı Doğrulama: Kodu tüket ve doğrulanmış işaretle (T-014)
        otp.setUsed(true);
        otp.setVerified(true);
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
