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

import org.junit.jupiter.api.Disabled;

/**
 * AuthFlowTest: SMS OTP akışlarını test eden birim test sınıfıydı.
 * T-056 kapsamında SMS OTP tamamen kaldırıldığı için devre dışı bırakılmıştır.
 */
@Disabled("T-056: SMS OTP kanalı kaldırıldı")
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
        PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
        PasswordBreachChecker passwordBreachChecker = mock(PasswordBreachChecker.class);
        var activityService = mock(com.hankabakc.analyzepanel.membership.service.ActivityService.class);
        var securityUtils = mock(com.hankabakc.analyzepanel.core.security.SecurityUtils.class);
        var auditLogRepository = mock(com.hankabakc.analyzepanel.core.audit.repository.AuditLogRepository.class);
        when(securityUtils.getCurrentLoginChannel()).thenReturn("pwd");

        authService = new AuthService(
                userRepository,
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
    }

    @Test
    @DisplayName("OTP İsteği: Numara kayıtlı olsun veya olmasın kod üretilir ve gönderilir (K3 - Enumeration Önleme)")
    void testOtpRequest_Success_NoUserEnumeration() {
        // T-056: SMS OTP kaldırıldı
    }

    @Test
    @DisplayName("OTP İsteği: Son koddan sonra bekleme süresi dolmadan yeni kod istenemez (T-014: 429 ve Retry-After)")
    void testOtpRequest_CooldownEnforced() {
        // T-056: SMS OTP kaldırıldı
    }

    @Test
    @DisplayName("OTP Doğrulama (Kayıtlı Kullanıcı): Giriş başarılı, kod tüketilir ve oturum token'ları döner")
    void testOtpVerify_RegisteredUser_Success() {
        // T-056: SMS OTP kaldırıldı
    }

    @Test
    @DisplayName("T-005: OTP Doğrulama (Kayıtsız Kullanıcı): registered: false döner ve kod veritabanında tüketilir (K3)")
    void testOtpVerify_UnregisteredUser_Success_ConsumesCodeAndReturnsFalse() {
        // T-056: SMS OTP kaldırıldı
    }

    @Test
    @DisplayName("B-2 Güvenlik: Ortada hiç OTP kaydı yokken verifyOtp çağrıldığında hata döner ve recordFailedAttempt çağrılmaz")
    void testOtp_NoOtpRequested_ThrowsInvalidCodeAndDoesNotRecordAttempt() {
        // T-056: SMS OTP kaldırıldı
    }

    @Test
    @DisplayName("B-5 & Kaba Kuvvet: Yanlış kod denemesinde OtpService.recordFailedAttempt çağrılır")
    void testOtp_WrongAttempt_DelegatesToOtpService() {
        // T-056: SMS OTP kaldırıldı
    }

    @Test
    @DisplayName("Hız Sınırı (Rate Limiter): Auth uçlarına dakikada 5'ten fazla istek atıldığında 429 ve Retry-After döner")
    void testRateLimitingFilter_AuthLimitAndRetryAfterHeader() throws ServletException, IOException {
        FilterChain filterChain = mock(FilterChain.class);

        // İlk 5 istek başarıyla geçmeli
        for (int i = 0; i < 5; i++) {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/auth/login");
            request.setRemoteAddr("192.168.1.100");
            MockHttpServletResponse response = new MockHttpServletResponse();

            rateLimitingFilter.doFilter(request, response, filterChain);
            assertEquals(200, response.getStatus());
        }

        // 6. istek 429 Too Many Requests ve Retry-After: 60 dönmeli
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        request.setRemoteAddr("192.168.1.100");
        MockHttpServletResponse response = new MockHttpServletResponse();

        rateLimitingFilter.doFilter(request, response, filterChain);

        assertEquals(429, response.getStatus());
        assertEquals("60", response.getHeader("Retry-After"));
        assertTrue(response.getContentAsString().contains("Hız sınırını aştınız"));
    }
}
