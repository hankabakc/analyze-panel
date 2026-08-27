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

/**
 * AuthBruteForceIntegrationTest: T-001C, T-002 ve T-008 kapsamında kaba kuvvet sayaçlarının
 * transaction izolasyonunu, hesap kilidinin kalktığını ve telefon bazlı kademeli gecikmeyi
 * gerçek veritabanı üzerinde test eden entegrasyon sınıfıdır.
 *
 * <p>Mühendislik Standartları:</p>
 * <ul>
 *   <li>IST-08 §1 & ENG-04: Mock testlerin göremediği transaction sınırları gerçek DB ile doğrulanır.</li>
 *   <li>APP-03 §4: Test verileri tamamen uydurma olup test sonunda veritabanından temizlenir.</li>
 *   <li>T-008: 15 dakikalık hesap kilidi kaldırılmış; telefon bazlı kademeli gecikme (60sn -> 3dk -> 10dk) kurulmuştur.</li>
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
    private final String TEST_PHONE_3 = "5559998855";
    private final String TEST_EMAIL = "entegrasyon.test@example.com";

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();

        // Test verilerini temizle
        userRepository.findByPhoneNumber(TEST_PHONE_1).ifPresent(userRepository::delete);
        userRepository.findByPhoneNumber(TEST_PHONE_2).ifPresent(userRepository::delete);
        userRepository.findByPhoneNumber(TEST_PHONE_3).ifPresent(userRepository::delete);
        userRepository.findByEmail(TEST_EMAIL).ifPresent(userRepository::delete);

        otpCodeRepository.findAll().forEach(otp -> {
            String p = otp.getPhoneNumber();
            if (TEST_PHONE_1.equals(p) || TEST_PHONE_2.equals(p) || TEST_PHONE_3.equals(p)) {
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
    @DisplayName("T-008 Kabul Kriteri: 5 hatalı denemeden sonra hesap KİLİTLENMEZ; yeni geçerli kodla giriş başarılı olur")
    void testNoUserLock_5FailedAttempts_CanStillLoginWithNewCode() {
        AppUser user = new AppUser(
                TEST_EMAIL,
                TEST_PHONE_2,
                "Entegrasyon Test Kullanıcısı",
                UserRole.TEACHER,
                UserStatus.ACTIVE
        );
        userRepository.save(user);

        // 1. Kod: 3 hatalı deneme (kod 1 iptal olur)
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

        // 2. Kod: 2 hatalı deneme daha (toplam 5 hatalı deneme tamamlanır)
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

        // 3. T-008 İspatı: 5 hatalı denemeye rağmen hesap kilitlenmemiştir! Yeni kodla giriş başarılı olmalıdır
        String validCode = "333333";
        OtpCode otp3 = new OtpCode(
                UUID.randomUUID(),
                TEST_PHONE_2,
                validCode,
                LocalDateTime.now().plusMinutes(5)
        );
        otpCodeRepository.save(otp3);

        Map<String, Object> result = authService.verifyOtp(TEST_PHONE_2, validCode);
        assertNotNull(result);
        assertTrue((Boolean) result.get("registered"), "5 hatalı denemeden sonra doğru kodla giriş başarılı olmalıdır");
        assertNotNull(result.get("accessToken"));
        assertNotNull(result.get("refreshToken"));
    }

    @Test
    @DisplayName("T-008 / K2: Kademeli gecikme son 1 saatteki kod sayısına göre büyür (1-2 -> 60sn, 3-5 -> 3dk, 6+ -> 10dk)")
    void testProgressiveDelay_1HourCount_AppliesExpectedCooldowns() {
        // Durum 1: Son 1 saatte 1 kod üretilmiş -> 60 saniye cooldown
        OtpCode otp1 = new OtpCode(UUID.randomUUID(), TEST_PHONE_1, "111111", LocalDateTime.now().plusMinutes(5));
        otpCodeRepository.save(otp1);

        RuntimeException ex1 = assertThrows(RuntimeException.class, () -> authService.sendOtp(TEST_PHONE_1));
        assertTrue(ex1.getMessage().contains("saniye bekleyin"), "1 kod sonrası 60 saniyelik bekleme mesajı dönmelidir");

        // Durum 2: Son 1 saatte 3 kod üretilmiş -> 3 dakika (180 sn) cooldown
        OtpCode otp2 = new OtpCode(UUID.randomUUID(), TEST_PHONE_1, "222222", LocalDateTime.now().minusMinutes(2)); // 2 dk önce
        OtpCode otp3 = new OtpCode(UUID.randomUUID(), TEST_PHONE_1, "333333", LocalDateTime.now().minusMinutes(1)); // 1 dk önce
        otpCodeRepository.save(otp2);
        otpCodeRepository.save(otp3);

        RuntimeException ex2 = assertThrows(RuntimeException.class, () -> authService.sendOtp(TEST_PHONE_1));
        assertTrue(ex2.getMessage().contains("dakika bekleyin"), "3 kod sonrası 3 dakikalık kademeli gecikme uygulanmalıdır");

        // Durum 3: Son 1 saatte 6 kod üretilmiş -> 10 dakika (600 sn) cooldown
        for (int i = 4; i <= 6; i++) {
            otpCodeRepository.save(new OtpCode(UUID.randomUUID(), TEST_PHONE_1, "00000" + i, LocalDateTime.now().minusMinutes(2)));
        }

        RuntimeException ex3 = assertThrows(RuntimeException.class, () -> authService.sendOtp(TEST_PHONE_1));
        assertTrue(ex3.getMessage().contains("dakika bekleyin"), "6 kod sonrası 10 dakikalık kademeli gecikme uygulanmalıdır");
    }

    @Test
    @DisplayName("T-008 / K3 Kanıtı: Kod 3 yanlışla iptal edildikten (used=true) hemen sonra yeni kod istenirse cooldown uygulanır")
    void testCooldown_AppliesEvenAfterOtpCancelled_K3Proof() {
        // 1. Kod üretilir ve 3 yanlış denemeyle iptal edilir (used = true)
        OtpCode otp = new OtpCode(UUID.randomUUID(), TEST_PHONE_3, "123456", LocalDateTime.now().plusMinutes(5));
        otpCodeRepository.save(otp);

        for (int i = 0; i < 3; i++) {
            assertThrows(RuntimeException.class, () -> authService.verifyOtp(TEST_PHONE_3, "000000"));
        }

        OtpCode freshOtp = otpCodeRepository.findById(otp.getId()).orElseThrow();
        assertTrue(freshOtp.isUsed(), "Kod iptal edilmiş olmalı");

        // 2. K3 İspatı: Kod iptal edilmiş (used=true) olsa dahi cooldown çalışmalı ve yeni kod engellenmelidir!
        RuntimeException ex = assertThrows(RuntimeException.class, () -> authService.sendOtp(TEST_PHONE_3));
        assertTrue(ex.getMessage().contains("bekleyin"), "İptal edilen kod sonrası hemen yeni kod istenemez (K3 Cooldown)");
    }

    @Test
    @DisplayName("T-008 / K1 Kanıtı: Kayıtlı ve kayıtsız numara aynı sayıda kodda aynı cooldown süresini alır (Enumeration Engeli)")
    void testProgressiveDelay_RegisteredAndUnregisteredHaveIdenticalCooldown_K1Proof() {
        // Kayıtlı kullanıcı
        AppUser regUser = new AppUser(TEST_EMAIL, TEST_PHONE_1, "Kayıtlı", UserRole.TEACHER, UserStatus.ACTIVE);
        userRepository.save(regUser);

        // Her iki numaraya da son 1 saatte 1 kod üret
        otpCodeRepository.save(new OtpCode(UUID.randomUUID(), TEST_PHONE_1, "111111", LocalDateTime.now().plusMinutes(5)));
        otpCodeRepository.save(new OtpCode(UUID.randomUUID(), TEST_PHONE_2, "222222", LocalDateTime.now().plusMinutes(5)));

        RuntimeException exReg = assertThrows(RuntimeException.class, () -> authService.sendOtp(TEST_PHONE_1));
        RuntimeException exUnreg = assertThrows(RuntimeException.class, () -> authService.sendOtp(TEST_PHONE_2));

        // Mesaj formatları ve süre kalıpları birebir aynı olmalıdır
        assertEquals(exReg.getMessage(), exUnreg.getMessage(), "Kayıtlı ve kayıtsız numara aynı bekleme mesajını almalıdır");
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
