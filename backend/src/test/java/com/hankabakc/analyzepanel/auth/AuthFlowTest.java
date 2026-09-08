package com.hankabakc.analyzepanel.auth;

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
import com.hankabakc.analyzepanel.auth.service.PasswordBreachChecker;
import com.hankabakc.analyzepanel.auth.service.RefreshTokenService;
import com.hankabakc.analyzepanel.core.security.RateLimitingFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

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
 * AuthFlowTest: Giriş, OTP doğrulama, hız sınırı ve kaba kuvvet koruma
 * akışlarını test eden birim test sınıfıdır.
 * 
 * <p>Mühendislik Standartları:</p>
 * <ul>
 *   <li>APP-03 §4: Test verileri tamamen uydurma (fictitious) olup gerçek öğrenci/öğretmen verisi içermez.</li>
 *   <li>ENG-11 §1.2: Kullanıcı sayımı engellenmiştir; hata mesajları ayrıştırıcı değildir.</li>
 *   <li>T-008: Hesap kilidi kaldırılmış, telefon bazlı kademeli gecikme ve 3 kod denemesi sınırı kurulmuştur.</li>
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
        PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
        PasswordBreachChecker passwordBreachChecker = mock(PasswordBreachChecker.class);
        // T-037: Aktiflik kaydı girişin yan etkisidir; bu birim testte sahte nesne yeterli.
        var activityService = mock(com.hankabakc.analyzepanel.membership.service.ActivityService.class);
        // T-041C / B-73: Bağımlılıklar sahte nesne olarak verilir, yapıcıya null geçilmez
        var securityUtils = mock(com.hankabakc.analyzepanel.core.security.SecurityUtils.class);
        var auditLogRepository = mock(com.hankabakc.analyzepanel.core.audit.repository.AuditLogRepository.class);
        when(securityUtils.getCurrentLoginChannel()).thenReturn("pwd");

        authService = new AuthService(
                userRepository,
                otpCodeRepository,
                otpService,
                jwtService,
                refreshTokenService,
                blacklistedTokenRepository,
                passwordEncoder,
                passwordBreachChecker,
                activityService,
                securityUtils,
                auditLogRepository
        );

        rateLimitingFilter = new RateLimitingFilter();

        when(jwtService.generateToken(anyString())).thenReturn("mock.access.token");
        when(jwtService.generateToken(anyString(), anyString())).thenReturn("mock.access.token");
        when(refreshTokenService.createRefreshToken(any(AppUser.class))).thenReturn("mock-refresh-token");
        when(refreshTokenService.createRefreshToken(any(AppUser.class), anyBoolean())).thenReturn("mock-refresh-token");
        when(refreshTokenService.createRefreshToken(any(AppUser.class), anyBoolean(), anyString())).thenReturn("mock-refresh-token");
    }

    @Test
    @DisplayName("OTP İsteği: Numara kayıtlı olsun veya olmasın kod üretilir ve gönderilir (K3 - Enumeration Önleme)")
    void testOtpRequest_Success_NoUserEnumeration() {
        when(otpCodeRepository.findTopByPhoneNumberAndVerifiedTrueOrderByCreatedAtDesc(DUMMY_PHONE))
                .thenReturn(Optional.empty());
        when(otpCodeRepository.findTopByPhoneNumberOrderByCreatedAtDesc(DUMMY_PHONE))
                .thenReturn(Optional.empty());
        when(otpCodeRepository.countByPhoneNumberAndVerifiedFalseAndCreatedAtAfter(eq(DUMMY_PHONE), any()))
                .thenReturn(0L);

        assertDoesNotThrow(() -> authService.sendOtp(DUMMY_PHONE));
        verify(otpService).createAndSendOtp(DUMMY_PHONE);
    }

    @Test
    @DisplayName("OTP İsteği: Son koddan sonra bekleme süresi dolmadan yeni kod istenemez (T-014: 429 ve Retry-After)")
    void testOtpRequest_CooldownEnforced() {
        OtpCode recentOtp = new OtpCode(UUID.randomUUID(), DUMMY_PHONE, DUMMY_CODE, LocalDateTime.now());
        when(otpCodeRepository.findTopByPhoneNumberAndVerifiedTrueOrderByCreatedAtDesc(DUMMY_PHONE))
                .thenReturn(Optional.empty());
        when(otpCodeRepository.countByPhoneNumberAndVerifiedFalseAndCreatedAtAfter(eq(DUMMY_PHONE), any()))
                .thenReturn(1L);
        when(otpCodeRepository.findTopByPhoneNumberOrderByCreatedAtDesc(DUMMY_PHONE))
                .thenReturn(Optional.of(recentOtp));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> authService.sendOtp(DUMMY_PHONE));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, ex.getStatusCode());
        assertTrue(ex.getReason().contains("bekleyin"));
        assertNotNull(ex.getHeaders().getFirst("Retry-After"));
        verify(otpService, never()).createAndSendOtp(anyString());
    }

    @Test
    @DisplayName("OTP Doğrulama (Kayıtlı Kullanıcı): Giriş başarılı, kod tüketilir ve oturum token'ları döner")
    void testOtpVerify_RegisteredUser_Success() {
        AppUser registeredUser = new AppUser(
                DUMMY_EMAIL,
                DUMMY_PHONE,
                "Fatma Öğretmen",
                UserRole.TEACHER,
                UserStatus.ACTIVE
        );
        registeredUser.setId(UUID.randomUUID());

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
    }

    @Test
    @DisplayName("T-005: OTP Doğrulama (Kayıtsız Kullanıcı): registered: false döner ve kod veritabanında tüketilir (K3)")
    void testOtpVerify_UnregisteredUser_Success_ConsumesCodeAndReturnsFalse() {
        OtpCode validOtp = new OtpCode(UUID.randomUUID(), DUMMY_PHONE, DUMMY_CODE, LocalDateTime.now().plusMinutes(5));

        when(userRepository.findByPhoneNumber(DUMMY_PHONE)).thenReturn(Optional.empty());
        when(otpCodeRepository.findTopByPhoneNumberAndUsedFalseOrderByCreatedAtDesc(DUMMY_PHONE))
                .thenReturn(Optional.of(validOtp));

        Map<String, Object> result = authService.verifyOtp(DUMMY_PHONE, DUMMY_CODE);

        assertFalse((Boolean) result.get("registered"));
        assertNull(result.get("accessToken"));
        assertNull(result.get("user"));

        // Kod doğrulanıp hemen tüketilmeli (T-005 / K3)
        assertTrue(validOtp.isUsed());
        verify(otpCodeRepository).save(validOtp);
    }

    @Test
    @DisplayName("B-2 Güvenlik: Ortada hiç OTP kaydı yokken verifyOtp çağrıldığında hata döner ve recordFailedAttempt çağrılmaz")
    void testOtp_NoOtpRequested_ThrowsInvalidCodeAndDoesNotRecordAttempt() {
        AppUser registeredUser = new AppUser(
                DUMMY_EMAIL,
                DUMMY_PHONE,
                "Ayşe Öğretmen",
                UserRole.TEACHER,
                UserStatus.ACTIVE
        );
        registeredUser.setId(UUID.randomUUID());
        when(userRepository.findByPhoneNumber(DUMMY_PHONE)).thenReturn(Optional.of(registeredUser));
        when(otpCodeRepository.findTopByPhoneNumberAndUsedFalseOrderByCreatedAtDesc(DUMMY_PHONE))
                .thenReturn(Optional.empty()); // Hiç OTP istenmemiş

        // Saldırgan 5 kez art arda kod doğrulamayı dener
        for (int i = 0; i < 5; i++) {
            RuntimeException ex = assertThrows(RuntimeException.class, () -> authService.verifyOtp(DUMMY_PHONE, "123456"));
            assertEquals("Geçersiz veya süresi dolmuş kod.", ex.getMessage());
        }

        verify(otpService, never()).recordFailedAttempt(any());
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
        verify(otpService).recordFailedAttempt(eq(otp.getId()));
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
