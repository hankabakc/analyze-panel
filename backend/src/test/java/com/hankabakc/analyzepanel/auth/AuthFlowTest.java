package com.hankabakc.analyzepanel.auth;

import com.hankabakc.analyzepanel.auth.dto.RegisterRequest;
import com.hankabakc.analyzepanel.auth.entity.AppUser;
import com.hankabakc.analyzepanel.auth.entity.OtpCode;
import com.hankabakc.analyzepanel.auth.enums.UserRole;
import com.hankabakc.analyzepanel.auth.enums.UserStatus;
import com.hankabakc.analyzepanel.auth.repository.AppUserRepository;
import com.hankabakc.analyzepanel.auth.repository.BlacklistedTokenRepository;
import com.hankabakc.analyzepanel.auth.repository.OtpCodeRepository;
import com.hankabakc.analyzepanel.auth.service.AuthService;
import com.hankabakc.analyzepanel.auth.service.JwtService;
import com.hankabakc.analyzepanel.auth.service.OtpService;
import com.hankabakc.analyzepanel.auth.service.RefreshTokenService;
import com.hankabakc.analyzepanel.core.security.RateLimitingFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * AuthFlowTest: T-001, T-001B ve T-001C gereğince telefon + SMS OTP tabanlı kimlik doğrulama,
 * kaba kuvvet koruması, kullanıcı sayımı (enumeration) önleme ve hız sınırı
 * mekanizmalarını doğrulayan birim test sınıfıdır.
 *
 * <p>Mühendislik Standartları:</p>
 * <ul>
 *   <li>APP-03 §4: Test verileri tamamen uydurma (fictitious) olup gerçek öğrenci/öğretmen
 *       verisi içermez.</li>
 *   <li>ENG-11 §1.2: Kullanıcı sayımı engellenmiştir; hata mesajları ayrıştırıcı değildir.</li>
 *   <li>ENG-11 §1.3: Kaba kuvvet koruması (3 kod / 5 kullanıcı denemesi).</li>
 * </ul>
 */
class AuthFlowTest {

    private AppUserRepository userRepository;
    private OtpCodeRepository otpCodeRepository;
    private OtpService otpService;
    private JwtService jwtService;
    private RefreshTokenService refreshTokenService;
    private BlacklistedTokenRepository blacklistedTokenRepository;

    private AuthService authService;
    private RateLimitingFilter rateLimitingFilter;

    private final String DUMMY_PHONE = "5550001122";
    private final String DUMMY_EMAIL = "ogretmen.test@example.com";
    private final String DUMMY_CODE = "123456";

    @BeforeEach
    void setUp() {
        userRepository = mock(AppUserRepository.class);
        otpCodeRepository = mock(OtpCodeRepository.class);
        otpService = mock(OtpService.class);
        jwtService = mock(JwtService.class);
        refreshTokenService = mock(RefreshTokenService.class);
        blacklistedTokenRepository = mock(BlacklistedTokenRepository.class);

        authService = new AuthService(
                userRepository,
                otpCodeRepository,
                otpService,
                jwtService,
                refreshTokenService,
                blacklistedTokenRepository
        );

        rateLimitingFilter = new RateLimitingFilter();

        when(jwtService.generateToken(anyString())).thenReturn("mock.access.token");
        when(refreshTokenService.createRefreshToken(any(AppUser.class))).thenReturn("mock-refresh-token");
    }

    @Test
    @DisplayName("OTP İsteği: Numara kayıtlı olsun veya olmasın kod üretilir ve gönderilir (K3 - Enumeration Önleme)")
    void testOtpRequest_Success_NoUserEnumeration() {
        when(otpCodeRepository.findTopByPhoneNumberAndUsedFalseOrderByCreatedAtDesc(DUMMY_PHONE))
                .thenReturn(Optional.empty());

        // Kayıtsız numara testi
        when(userRepository.findByPhoneNumber(DUMMY_PHONE)).thenReturn(Optional.empty());
        assertDoesNotThrow(() -> authService.sendOtp(DUMMY_PHONE));
        verify(otpService, times(1)).createAndSendOtp(DUMMY_PHONE);

        // Kayıtlı numara testi (Aynı başarı çıktısı dönmelidir)
        AppUser registeredUser = new AppUser(
                UUID.randomUUID(),
                DUMMY_EMAIL,
                DUMMY_PHONE,
                "Ahmet Öğretmen",
                UserRole.TEACHER,
                UserStatus.ACTIVE
        );
        when(userRepository.findByPhoneNumber(DUMMY_PHONE)).thenReturn(Optional.of(registeredUser));
        assertDoesNotThrow(() -> authService.sendOtp(DUMMY_PHONE));
        verify(otpService, times(2)).createAndSendOtp(DUMMY_PHONE);
    }

    @Test
    @DisplayName("OTP İsteği: 60 saniyelik cooldown süresi içinde tekrar istek atılamaz")
    void testOtpRequest_CooldownEnforced() {
        OtpCode recentOtp = new OtpCode(UUID.randomUUID(), DUMMY_PHONE, DUMMY_CODE, LocalDateTime.now().plusMinutes(5));
        when(otpCodeRepository.findTopByPhoneNumberAndUsedFalseOrderByCreatedAtDesc(DUMMY_PHONE))
                .thenReturn(Optional.of(recentOtp));

        RuntimeException ex = assertThrows(RuntimeException.class, () -> authService.sendOtp(DUMMY_PHONE));
        assertTrue(ex.getMessage().contains("60 saniye bekleyin"));
        verify(otpService, never()).createAndSendOtp(anyString());
    }

    @Test
    @DisplayName("OTP Doğrulama (Kayıtlı Kullanıcı): Giriş başarılı, kod tüketilir ve oturum token'ları döner")
    void testOtpVerify_RegisteredUser_Success() {
        AppUser registeredUser = new AppUser(
                UUID.randomUUID(),
                DUMMY_EMAIL,
                DUMMY_PHONE,
                "Fatma Öğretmen",
                UserRole.TEACHER,
                UserStatus.ACTIVE
        );
        registeredUser.setFailedLoginAttempts(2);

        OtpCode validOtp = new OtpCode(UUID.randomUUID(), DUMMY_PHONE, DUMMY_CODE, LocalDateTime.now().plusMinutes(5));

        when(userRepository.findByPhoneNumber(DUMMY_PHONE)).thenReturn(Optional.of(registeredUser));
        when(otpCodeRepository.findTopByPhoneNumberAndUsedFalseOrderByCreatedAtDesc(DUMMY_PHONE))
                .thenReturn(Optional.of(validOtp));

        Map<String, Object> result = authService.verifyOtp(DUMMY_PHONE, DUMMY_CODE);

        assertTrue((Boolean) result.get("registered"));
        assertNotNull(result.get("accessToken"));
        assertNotNull(result.get("refreshToken"));
        assertNotNull(result.get("user"));

        // Kod tüketilmiş olmalı
        assertTrue(validOtp.isUsed());
        verify(otpCodeRepository).save(validOtp);

        // Kullanıcının hatalı denemeleri sıfırlanmış olmalı
        assertEquals(0, registeredUser.getFailedLoginAttempts());
        assertNull(registeredUser.getLockTime());
        verify(userRepository).save(registeredUser);
    }

    @Test
    @DisplayName("OTP Doğrulama (Kayıtsız Kullanıcı): registered: false döner ve kod tüketilmez (K2)")
    void testOtpVerify_UnregisteredUser_Success_DoesNotConsumeCode() {
        OtpCode validOtp = new OtpCode(UUID.randomUUID(), DUMMY_PHONE, DUMMY_CODE, LocalDateTime.now().plusMinutes(5));

        when(userRepository.findByPhoneNumber(DUMMY_PHONE)).thenReturn(Optional.empty());
        when(otpCodeRepository.findTopByPhoneNumberAndUsedFalseOrderByCreatedAtDesc(DUMMY_PHONE))
                .thenReturn(Optional.of(validOtp));

        Map<String, Object> result = authService.verifyOtp(DUMMY_PHONE, DUMMY_CODE);

        assertFalse((Boolean) result.get("registered"));
        assertNull(result.get("accessToken"));
        assertNull(result.get("user"));

        // Kod henüz tüketilmemeli (register adımında kullanılacak)
        assertFalse(validOtp.isUsed());
        verify(otpCodeRepository, never()).save(validOtp);
    }

    @Test
    @DisplayName("Kayıt Akışı: Doğru kod ile kullanıcı PENDING olarak kaydedilir ve kod tüketilir (K2)")
    void testRegister_Success_WithOtpProof() {
        RegisterRequest request = new RegisterRequest(
                "yeni.ogretmen@example.com",
                DUMMY_PHONE,
                "Mehmet Öğretmen",
                DUMMY_CODE,
                UserRole.TEACHER
        );

        OtpCode validOtp = new OtpCode(UUID.randomUUID(), DUMMY_PHONE, DUMMY_CODE, LocalDateTime.now().plusMinutes(5));

        when(userRepository.findByEmail(request.email())).thenReturn(Optional.empty());
        when(userRepository.findByPhoneNumber(request.phoneNumber())).thenReturn(Optional.empty());
        when(otpCodeRepository.findTopByPhoneNumberAndUsedFalseOrderByCreatedAtDesc(DUMMY_PHONE))
                .thenReturn(Optional.of(validOtp));

        Map<String, Object> result = authService.register(request);

        assertTrue((Boolean) result.get("registered"));
        assertNotNull(result.get("accessToken"));
        assertNotNull(result.get("refreshToken"));

        // Kod register işlemi ile birlikte tüketilmeli
        assertTrue(validOtp.isUsed());
        verify(otpCodeRepository).save(validOtp);

        // Kullanıcı kaydedilmiş olmalı
        ArgumentCaptor<AppUser> userCaptor = ArgumentCaptor.forClass(AppUser.class);
        verify(userRepository).saveAndFlush(userCaptor.capture());
        AppUser savedUser = userCaptor.getValue();
        assertEquals(request.email(), savedUser.getEmail());
        assertEquals(request.phoneNumber(), savedUser.getPhoneNumber());
        assertEquals(UserStatus.PENDING, savedUser.getStatus());
    }

    @Test
    @DisplayName("Kayıt Akışı: Hatalı veya süresi dolmuş kod ile kayıt reddedilir, kullanıcı oluşturulmaz")
    void testRegister_InvalidOtp_Fails() {
        RegisterRequest request = new RegisterRequest(
                "yeni.ogrenci@example.com",
                DUMMY_PHONE,
                "Can Öğrenci",
                "999999", // Yanlış kod
                UserRole.STUDENT
        );

        OtpCode validOtp = new OtpCode(UUID.randomUUID(), DUMMY_PHONE, DUMMY_CODE, LocalDateTime.now().plusMinutes(5));

        when(userRepository.findByEmail(request.email())).thenReturn(Optional.empty());
        when(userRepository.findByPhoneNumber(request.phoneNumber())).thenReturn(Optional.empty());
        when(otpCodeRepository.findTopByPhoneNumberAndUsedFalseOrderByCreatedAtDesc(DUMMY_PHONE))
                .thenReturn(Optional.of(validOtp));

        RuntimeException ex = assertThrows(RuntimeException.class, () -> authService.register(request));
        assertEquals("Geçersiz veya süresi dolmuş kod.", ex.getMessage());

        verify(userRepository, never()).save(any());
        verify(userRepository, never()).saveAndFlush(any());
        verify(otpService).recordFailedAttempt(eq(validOtp.getId()), isNull());
    }

    @Test
    @DisplayName("B-1 Güvenlik: Kayıtlı telefon/e-posta ile yanlış kodla register çağrıldığında hesap varlığı sızdırılmaz")
    void testRegister_ExistingEmailOrPhone_WrongOtp_DoesNotLeakUserExistence() {
        RegisterRequest request = new RegisterRequest(
                DUMMY_EMAIL,
                DUMMY_PHONE,
                "Kayıtlı Kişi",
                "999999", // Yanlış kod
                UserRole.TEACHER
        );

        // E-posta ve telefon veritabanında zaten kayıtlı olsun
        AppUser existingUser = new AppUser(
                UUID.randomUUID(),
                DUMMY_EMAIL,
                DUMMY_PHONE,
                "Kayıtlı Kişi",
                UserRole.TEACHER,
                UserStatus.ACTIVE
        );
        when(userRepository.findByEmail(DUMMY_EMAIL)).thenReturn(Optional.of(existingUser));
        when(userRepository.findByPhoneNumber(DUMMY_PHONE)).thenReturn(Optional.of(existingUser));

        OtpCode validOtp = new OtpCode(UUID.randomUUID(), DUMMY_PHONE, DUMMY_CODE, LocalDateTime.now().plusMinutes(5));
        when(otpCodeRepository.findTopByPhoneNumberAndUsedFalseOrderByCreatedAtDesc(DUMMY_PHONE))
                .thenReturn(Optional.of(validOtp));

        // Yanlış kod girildiği için "zaten kullanılıyor" veya "zaten kayıtlı" HATASI ALINMAMALI;
        // doğrudan genel kod hatası dönmelidir (ENG-11 §1.2 - User Enumeration Koruması).
        RuntimeException ex = assertThrows(RuntimeException.class, () -> authService.register(request));
        assertEquals("Geçersiz veya süresi dolmuş kod.", ex.getMessage());
        assertFalse(ex.getMessage().contains("zaten"));
        verify(otpService).recordFailedAttempt(eq(validOtp.getId()), eq(existingUser.getId()));
    }

    @Test
    @DisplayName("B-2 Güvenlik: Ortada hiç OTP kaydı yokken verifyOtp çağrıldığında hesap kilitlenmez ve recordFailedAttempt çağrılmaz")
    void testOtp_NoOtpRequested_DoesNotIncrementAttemptsOrLockUser() {
        AppUser registeredUser = new AppUser(
                UUID.randomUUID(),
                DUMMY_EMAIL,
                DUMMY_PHONE,
                "Ayşe Öğretmen",
                UserRole.TEACHER,
                UserStatus.ACTIVE
        );
        when(userRepository.findByPhoneNumber(DUMMY_PHONE)).thenReturn(Optional.of(registeredUser));
        when(otpCodeRepository.findTopByPhoneNumberAndUsedFalseOrderByCreatedAtDesc(DUMMY_PHONE))
                .thenReturn(Optional.empty()); // Hiç OTP istenmemiş

        // Saldırgan 5 kez art arda kod doğrulamayı dener
        for (int i = 0; i < 5; i++) {
            RuntimeException ex = assertThrows(RuntimeException.class, () -> authService.verifyOtp(DUMMY_PHONE, "123456"));
            assertEquals("Geçersiz veya süresi dolmuş kod.", ex.getMessage());
        }

        // Kullanıcının deneme sayısı artmamalı, kaydedilmemeli ve recordFailedAttempt çağrılmamalı (B-2)
        assertEquals(0, registeredUser.getFailedLoginAttempts());
        assertNull(registeredUser.getLockTime());
        verify(userRepository, never()).save(registeredUser);
        verify(otpService, never()).recordFailedAttempt(any(), any());
    }

    @Test
    @DisplayName("B-5 & Kaba Kuvvet: Yanlış kod denemesinde OtpService.recordFailedAttempt çağrılır")
    void testOtp_WrongAttempt_DelegatesToOtpService() {
        OtpCode otp = new OtpCode(UUID.randomUUID(), DUMMY_PHONE, DUMMY_CODE, LocalDateTime.now().plusMinutes(5));

        when(userRepository.findByPhoneNumber(DUMMY_PHONE)).thenReturn(Optional.empty());
        when(otpCodeRepository.findTopByPhoneNumberAndUsedFalseOrderByCreatedAtDesc(DUMMY_PHONE))
                .thenReturn(Optional.of(otp));

        RuntimeException ex = assertThrows(RuntimeException.class, () -> authService.verifyOtp(DUMMY_PHONE, "000000"));
        assertEquals("Geçersiz veya süresi dolmuş kod.", ex.getMessage());

        // B-5: Hatalı deneme bağımsız transaction sahibi olan OtpService'e delege edilmelidir
        verify(otpService).recordFailedAttempt(eq(otp.getId()), isNull());
    }

    @Test
    @DisplayName("Kaba Kuvvet: Kilitli kullanıcı süresi bitene kadar giriş yapamaz")
    void testOtp_LockedUser_CannotLoginUntilLockExpires() {
        AppUser lockedUser = new AppUser(
                UUID.randomUUID(),
                DUMMY_EMAIL,
                DUMMY_PHONE,
                "Kilitli Öğretmen",
                UserRole.TEACHER,
                UserStatus.ACTIVE
        );
        lockedUser.setFailedLoginAttempts(5);
        lockedUser.setLockTime(LocalDateTime.now().minusMinutes(5)); // 5 dk önce kilitlenmiş, 10 dk daha var

        when(userRepository.findByPhoneNumber(DUMMY_PHONE)).thenReturn(Optional.of(lockedUser));

        RuntimeException lockEx = assertThrows(RuntimeException.class, () -> authService.verifyOtp(DUMMY_PHONE, DUMMY_CODE));
        assertTrue(lockEx.getMessage().contains("Hesabınız geçici olarak kilitlendi"));
        verify(otpCodeRepository, never()).findTopByPhoneNumberAndUsedFalseOrderByCreatedAtDesc(anyString());
    }

    @Test
    @DisplayName("Hız Sınırı (Rate Limiter): Auth uçlarına dakikada 5'ten fazla istek atıldığında 429 ve Retry-After döner")
    void testRateLimitingFilter_AuthLimitAndRetryAfterHeader() throws ServletException, IOException {
        FilterChain filterChain = mock(FilterChain.class);

        // İlk 5 istek başarıyla geçmeli
        for (int i = 0; i < 5; i++) {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/auth/otp/request");
            request.setRemoteAddr("192.168.1.100");
            MockHttpServletResponse response = new MockHttpServletResponse();

            rateLimitingFilter.doFilter(request, response, filterChain);
            assertEquals(200, response.getStatus());
        }

        // 6. istek 429 Too Many Requests ve Retry-After: 60 dönmeli
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/auth/otp/request");
        request.setRemoteAddr("192.168.1.100");
        MockHttpServletResponse response = new MockHttpServletResponse();

        rateLimitingFilter.doFilter(request, response, filterChain);

        assertEquals(429, response.getStatus());
        assertEquals("60", response.getHeader("Retry-After"));
        assertTrue(response.getContentAsString().contains("Hız sınırını aştınız"));
    }
}
