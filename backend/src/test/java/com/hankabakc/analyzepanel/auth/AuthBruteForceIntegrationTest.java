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
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * AuthBruteForceIntegrationTest: T-001C ve T-002 kapsamında kaba kuvvet sayaçlarının
 * transaction izolasyonunu ve /auth/me oturum sorgulama ucunu gerçek veritabanı
 * üzerinde test eden entegrasyon sınıfıdır.
 *
 * <p>Mühendislik Standartları:</p>
 * <ul>
 *   <li>IST-08 §1 & ENG-04: Mock testlerin göremediği transaction sınırları gerçek DB ile doğrulanır.</li>
 *   <li>APP-03 §4: Test verileri tamamen uydurma olup test sonunda veritabanından temizlenir.</li>
 * </ul>
 */
@SpringBootTest
class AuthBruteForceIntegrationTest {

    @Autowired
    private AuthService authService;

    @Autowired
    private AuthController authController;

    @Autowired
    private OtpCodeRepository otpCodeRepository;

    @Autowired
    private AppUserRepository userRepository;

    private final String TEST_PHONE_1 = "5559998877";
    private final String TEST_PHONE_2 = "5559998866";
    private final String TEST_EMAIL = "entegrasyon.test@example.com";

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();

        // Test verilerini temizle
        userRepository.findByPhoneNumber(TEST_PHONE_1).ifPresent(userRepository::delete);
        userRepository.findByPhoneNumber(TEST_PHONE_2).ifPresent(userRepository::delete);
        userRepository.findByEmail(TEST_EMAIL).ifPresent(userRepository::delete);

        otpCodeRepository.findAll().forEach(otp -> {
            if (TEST_PHONE_1.equals(otp.getPhoneNumber()) || TEST_PHONE_2.equals(otp.getPhoneNumber())) {
                otpCodeRepository.delete(otp);
            }
        });
    }

    @Test
    @DisplayName("B-5 Entegrasyon: Yanlış kod denemesinde attempts sayacı transaction rollback'e rağmen veritabanına kaydedilir ve 3 hatada kod iptal olur")
    void testOtpAttempts_PersistedAcrossTransactionRollback() {
        String correctCode = "123456";
        UUID otpId = UUID.randomUUID();

        // 1. Veritabanına aktif bir OTP kodu ekle
        OtpCode otp = new OtpCode(
                otpId,
                TEST_PHONE_1,
                correctCode,
                LocalDateTime.now().plusMinutes(5)
        );
        otpCodeRepository.save(otp);

        // 2. 1. Hatalı Deneme: verifyOtp RuntimeException fırlatır (Dış transaction rollback olur)
        assertThrows(RuntimeException.class, () -> authService.verifyOtp(TEST_PHONE_1, "000000"));

        // Veritabanından taze okuma yap: attempts = 1 olmalı (B-5 Çözümü: REQUIRES_NEW bağımsız transaction)
        OtpCode freshOtp1 = otpCodeRepository.findById(otpId).orElseThrow();
        assertEquals(1, freshOtp1.getAttempts(), "1. hatalı denemeden sonra attempts=1 veritabanına committed olmalıdır");
        assertFalse(freshOtp1.isUsed(), "1. denemede kod henüz iptal olmamalıdır");

        // 3. 2. Hatalı Deneme
        assertThrows(RuntimeException.class, () -> authService.verifyOtp(TEST_PHONE_1, "000000"));
        OtpCode freshOtp2 = otpCodeRepository.findById(otpId).orElseThrow();
        assertEquals(2, freshOtp2.getAttempts());
        assertFalse(freshOtp2.isUsed());

        // 4. 3. Hatalı Deneme: 3. denemede kod veritabanında iptal edilmelidir (used = true)
        assertThrows(RuntimeException.class, () -> authService.verifyOtp(TEST_PHONE_1, "000000"));
        OtpCode freshOtp3 = otpCodeRepository.findById(otpId).orElseThrow();
        assertEquals(3, freshOtp3.getAttempts());
        assertTrue(freshOtp3.isUsed(), "3. hatalı denemede kod iptal edilmiş (is_used=true) olarak veritabanına yazılmalıdır");

        // 5. 4. Deneme (Doğru kodla bile olsa iptal edildiği için başarısız olmalıdır)
        RuntimeException ex = assertThrows(RuntimeException.class, () -> authService.verifyOtp(TEST_PHONE_1, correctCode));
        assertEquals("Geçersiz veya süresi dolmuş kod.", ex.getMessage());
    }

    @Test
    @DisplayName("B-5 Entegrasyon: Aktif kodlar üzerinden 5 hatalı denemede kullanıcının hesabı 15 dakika kilitlenir ve lock_time veritabanına committed olur")
    void testUserLock_PersistedAcrossTransactionRollback() {
        UUID userId = UUID.randomUUID();
        AppUser user = new AppUser(
                userId,
                TEST_EMAIL,
                TEST_PHONE_2,
                "Entegrasyon Test Kullanıcısı",
                UserRole.TEACHER,
                UserStatus.ACTIVE
        );
        userRepository.save(user);

        // 1. Kod: 3 hatalı deneme (kod 1 iptal olur, kullanıcının failedLoginAttempts = 3 olur)
        OtpCode otp1 = new OtpCode(
                UUID.randomUUID(),
                TEST_PHONE_2,
                "111111",
                LocalDateTime.now().plusMinutes(5)
        );
        otpCodeRepository.save(otp1);

        for (int i = 0; i < 3; i++) {
            assertThrows(RuntimeException.class, () -> authService.verifyOtp(TEST_PHONE_2, "000000"));
        }

        // 2. Kod: 2 hatalı deneme daha (kullanıcının failedLoginAttempts = 5 olur ve 15 dk kilitlenir)
        OtpCode otp2 = new OtpCode(
                UUID.randomUUID(),
                TEST_PHONE_2,
                "222222",
                LocalDateTime.now().plusMinutes(5)
        );
        otpCodeRepository.save(otp2);

        for (int i = 0; i < 2; i++) {
            assertThrows(RuntimeException.class, () -> authService.verifyOtp(TEST_PHONE_2, "000000"));
        }

        // Veritabanından taze kullanıcı kaydını oku
        AppUser lockedUser = userRepository.findById(userId).orElseThrow();
        assertEquals(5, lockedUser.getFailedLoginAttempts(), "5 hatalı deneme sonrası veritabanında failedLoginAttempts=5 olmalıdır");
        assertNotNull(lockedUser.getLockTime(), "5 hatalı deneme sonrası lockTime veritabanına yazılmış olmalıdır");

        // 3. Yeni bir kod istense ve doğru girilse bile hesap kilit hatası dönmelidir
        OtpCode otp3 = new OtpCode(
                UUID.randomUUID(),
                TEST_PHONE_2,
                "333333",
                LocalDateTime.now().plusMinutes(5)
        );
        otpCodeRepository.save(otp3);

        RuntimeException lockEx = assertThrows(RuntimeException.class, () -> authService.verifyOtp(TEST_PHONE_2, "333333"));
        assertTrue(lockEx.getMessage().contains("Hesabınız geçici olarak kilitlendi"));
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
        UUID userId = UUID.randomUUID();
        AppUser user = new AppUser(
                userId,
                TEST_EMAIL,
                TEST_PHONE_1,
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
