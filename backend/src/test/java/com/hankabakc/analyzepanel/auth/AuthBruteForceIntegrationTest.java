package com.hankabakc.analyzepanel.auth;

import com.hankabakc.analyzepanel.auth.controller.AuthController;
import com.hankabakc.analyzepanel.auth.dto.UserDto;
import com.hankabakc.analyzepanel.auth.entity.AppUser;
import com.hankabakc.analyzepanel.auth.entity.OtpCode;
import com.hankabakc.analyzepanel.auth.enums.UserRole;
import com.hankabakc.analyzepanel.auth.enums.UserStatus;
import com.hankabakc.analyzepanel.auth.repository.AppUserRepository;
import com.hankabakc.analyzepanel.auth.repository.OtpCodeRepository;
import com.hankabakc.analyzepanel.auth.service.AuthService;
import com.hankabakc.analyzepanel.core.model.ApiResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Disabled;

/**
 * AuthBruteForceIntegrationTest: SMS OTP kaba kuvvet ve kademeli gecikme testleriydi.
 * T-056 kapsamında SMS OTP tamamen kaldırıldığı için devre dışı bırakılmıştır.
 */
@Disabled("T-056: SMS OTP kanalı kaldırıldı")
@SpringBootTest
class AuthBruteForceIntegrationTest {

    @Autowired
    private AuthService authService;

    @Autowired
    private AuthController authController;

    @Autowired
    private AppUserRepository userRepository;

    private final String TEST_PHONE_1 = "5559998877";
    private final String TEST_PHONE_2 = "5559998866";
    private final String TEST_PHONE_3 = "5559998855";
    private final String TEST_EMAIL = "entegrasyon.test@example.com";

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        userRepository.findByEmail(TEST_EMAIL).ifPresent(userRepository::delete);
    }

    @Test
    @DisplayName("B-5 Entegrasyon: Yanlış kod denemesinde attempts sayacı transaction rollback'e rağmen veritabanına kaydedilir ve 3 hatada kod iptal olur")
    void testOtpAttempts_PersistedAcrossTransactionRollback() {
        // T-056: SMS OTP kanalı kaldırıldı
    }

    @Test
    @DisplayName("T-008 Kabul Kriteri: 5 hatalı denemeden sonra hesap KİLİTLENMEZ; yeni geçerli kodla giriş başarılı olur")
    void testNoUserLock_5FailedAttempts_CanStillLoginWithNewCode() {
        // T-056: SMS OTP kanalı kaldırıldı
    }

    @Test
    @DisplayName("T-008 / K2 & T-014: Kademeli gecikme son 1 saatteki karşılıksız kod sayısına göre büyür ve 429 + Retry-After döner")
    void testProgressiveDelay_1HourCount_AppliesExpectedCooldowns() {
        // T-056: SMS OTP kanalı kaldırıldı
    }

    @Test
    @DisplayName("T-014 Kabul Kriteri 1: Meşru kullanıcı 4 tam döngü (iste -> doğrula -> çıkış) yaptığında eşik asla 3 dakikaya yükselmez")
    void testLegitimateUser_4Cycles_ThresholdNeverExceedsBase60s() {
        // T-056: SMS OTP kanalı kaldırıldı
    }

    @Test
    @DisplayName("T-014 Kabul Kriteri 3: Kod 3 yanlışla yakıldıktan sonra yeni kod istendiğinde eşikten kaçılamaz (Karşılıksız sayılır)")
    void testCooldown_AppliesEvenAfterOtpCancelled_CannotBypassThreshold() {
        // T-056: SMS OTP kanalı kaldırıldı
    }

    @Test
    @DisplayName("T-008 / K1 & T-014 & T-014B Kanıtı: Kayıtlı ve kayıtsız numara aynı sayıda kodda aynı 429 bekleme süresini alır (Flaky-Free)")
    void testProgressiveDelay_RegisteredAndUnregisteredHaveIdenticalCooldown_K1Proof() {
        // T-056: SMS OTP kanalı kaldırıldı
    }

    @Test
    @DisplayName("T-002 Entegrasyon: Oturum yokken /api/v1/auth/me 401 Unauthorized fırlatır")
    void testMe_Unauthenticated_Throws401() {
        SecurityContextHolder.clearContext();
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> authController.me());
        assertEquals(401, ex.getStatusCode().value());
    }

    @Test
    @DisplayName("T-002 Entegrasyon: Oturum açıkken /api/v1/auth/me geçerli UserDto döner")
    void testMe_Authenticated_ReturnsUserDto() {
        AppUser user = new AppUser(
                TEST_EMAIL,
                "Ayşe Öğretmen",
                UserRole.TEACHER,
                UserStatus.ACTIVE
        );
        userRepository.save(user);

        // SecurityContext'e kimlik bilgisini yerleştir
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                TEST_EMAIL, null, Collections.emptyList()
        );
        SecurityContextHolder.getContext().setAuthentication(auth);

        ApiResponse<UserDto> response = authController.me();
        assertNotNull(response);
        assertTrue(response.success());
        assertNotNull(response.data());
        assertEquals(TEST_EMAIL, response.data().email());
        assertEquals("Ayşe Öğretmen", response.data().fullName());
        assertEquals(UserRole.TEACHER, response.data().role());
    }
}
