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
    @DisplayName("T-008 / K2 & T-014: Kademeli gecikme son 1 saatteki karşılıksız kod sayısına göre büyür ve 429 + Retry-After döner")
    void testProgressiveDelay_1HourCount_AppliesExpectedCooldowns() {
        // Durum 1: Son 1 saatte 1 karşılıksız kod üretilmiş -> 60 saniye cooldown
        OtpCode otp1 = new OtpCode(UUID.randomUUID(), TEST_PHONE_1, "111111", LocalDateTime.now().plusMinutes(5));
        otpCodeRepository.save(otp1);

        ResponseStatusException ex1 = assertThrows(ResponseStatusException.class, () -> authService.sendOtp(TEST_PHONE_1));
        assertEquals(429, ex1.getStatusCode().value());
        int retryAfter1 = Integer.parseInt(ex1.getHeaders().getFirst("Retry-After"));
        assertTrue(retryAfter1 > 0 && retryAfter1 <= 60, "1 kod sonrası 60 saniyelik kademe uygulanmalıdır (Fiili: " + retryAfter1 + ")");

        // Durum 2: Son 1 saatte 3 karşılıksız kod üretilmiş -> 3 dakika (180 sn) cooldown
        OtpCode otp2 = new OtpCode(UUID.randomUUID(), TEST_PHONE_1, "222222", LocalDateTime.now().plusMinutes(5));
        otp2.setCreatedAt(LocalDateTime.now().minusMinutes(2)); // 2 dk önce
        OtpCode otp3 = new OtpCode(UUID.randomUUID(), TEST_PHONE_1, "333333", LocalDateTime.now().plusMinutes(5));
        otp3.setCreatedAt(LocalDateTime.now().minusMinutes(1)); // 1 dk önce
        otpCodeRepository.save(otp2);
        otpCodeRepository.save(otp3);

        ResponseStatusException ex2 = assertThrows(ResponseStatusException.class, () -> authService.sendOtp(TEST_PHONE_1));
        assertEquals(429, ex2.getStatusCode().value());
        int retryAfter2 = Integer.parseInt(ex2.getHeaders().getFirst("Retry-After"));
        assertTrue(retryAfter2 > 60 && retryAfter2 <= 180, "3 kod sonrası 180 saniyelik kademe uygulanmalıdır (Fiili: " + retryAfter2 + ")");

        // Durum 3: Son 1 saatte 6 karşılıksız kod üretilmiş -> 10 dakika (600 sn) cooldown
        for (int i = 4; i <= 6; i++) {
            OtpCode otpi = new OtpCode(UUID.randomUUID(), TEST_PHONE_1, "00000" + i, LocalDateTime.now().plusMinutes(5));
            otpi.setCreatedAt(LocalDateTime.now().minusMinutes(2));
            otpCodeRepository.save(otpi);
        }

        ResponseStatusException ex3 = assertThrows(ResponseStatusException.class, () -> authService.sendOtp(TEST_PHONE_1));
        assertEquals(429, ex3.getStatusCode().value());
        int retryAfter3 = Integer.parseInt(ex3.getHeaders().getFirst("Retry-After"));
        assertTrue(retryAfter3 > 180 && retryAfter3 <= 600, "6 kod sonrası 600 saniyelik kademe uygulanmalıdır (Fiili: " + retryAfter3 + ")");
    }

    @Test
    @DisplayName("T-014 Kabul Kriteri 1: Meşru kullanıcı 4 tam döngü (iste -> doğrula -> çıkış) yaptığında eşik asla 3 dakikaya yükselmez")
    void testLegitimateUser_4Cycles_ThresholdNeverExceedsBase60s() {
        AppUser user = new AppUser(TEST_EMAIL, TEST_PHONE_1, "Meşru Öğretmen", UserRole.TEACHER, UserStatus.ACTIVE);
        userRepository.save(user);

        // 1. Döngü
        OtpCode otp1 = new OtpCode(UUID.randomUUID(), TEST_PHONE_1, "111111", LocalDateTime.now().plusMinutes(5));
        otp1.setCreatedAt(LocalDateTime.now().minusMinutes(10));
        otpCodeRepository.save(otp1);
        authService.verifyOtp(TEST_PHONE_1, "111111");

        // 2. Döngü
        OtpCode otp2 = new OtpCode(UUID.randomUUID(), TEST_PHONE_1, "222222", LocalDateTime.now().plusMinutes(5));
        otp2.setCreatedAt(LocalDateTime.now().minusMinutes(7));
        otpCodeRepository.save(otp2);
        authService.verifyOtp(TEST_PHONE_1, "222222");

        // 3. Döngü
        OtpCode otp3 = new OtpCode(UUID.randomUUID(), TEST_PHONE_1, "333333", LocalDateTime.now().plusMinutes(5));
        otp3.setCreatedAt(LocalDateTime.now().minusMinutes(4));
        otpCodeRepository.save(otp3);
        authService.verifyOtp(TEST_PHONE_1, "333333");

        // 4. Döngü: 3 başarılı doğrulama geçmiş olmasına rağmen karşılıksız kod sayısı 0'dır!
        // 4. kod üretilmek istendiğinde eşik taban (60 sn) olmalıdır (3 dk değil!).
        OtpCode otp4 = new OtpCode(UUID.randomUUID(), TEST_PHONE_1, "444444", LocalDateTime.now().plusMinutes(5));
        otp4.setCreatedAt(LocalDateTime.now().minusSeconds(10)); // 10 sn önce üretildi
        otpCodeRepository.save(otp4);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> authService.sendOtp(TEST_PHONE_1));
        assertEquals(429, ex.getStatusCode().value());
        int retryAfter = Integer.parseInt(ex.getHeaders().getFirst("Retry-After"));
        assertTrue(retryAfter > 0 && retryAfter <= 60, "4. istekte de eşik 60 saniye kalmalı, 'dakika bekleyin' olmamalıdır (Fiili: " + retryAfter + ")");
    }

    @Test
    @DisplayName("T-014 Kabul Kriteri 3: Kod 3 yanlışla yakıldıktan sonra yeni kod istendiğinde eşikten kaçılamaz (Karşılıksız sayılır)")
    void testCooldown_AppliesEvenAfterOtpCancelled_CannotBypassThreshold() {
        // 3 kod üretilir ve her biri 3 yanlış denemeyle yakılır
        for (int c = 1; c <= 3; c++) {
            OtpCode otp = new OtpCode(UUID.randomUUID(), TEST_PHONE_3, "12345" + c, LocalDateTime.now().plusMinutes(5));
            otp.setCreatedAt(LocalDateTime.now().minusMinutes(4 - c));
            otpCodeRepository.save(otp);
            for (int i = 0; i < 3; i++) {
                assertThrows(RuntimeException.class, () -> authService.verifyOtp(TEST_PHONE_3, "000000"));
            }
            OtpCode fresh = otpCodeRepository.findById(otp.getId()).orElseThrow();
            assertTrue(fresh.isUsed(), "Kod iptal edilmiş olmalı");
            assertFalse(fresh.isVerified(), "Yakılan kod verified=false kalmalı");
        }

        // T-014 İspatı: Yakılan 3 kod da karşılıksız sayıldığı için eşik 3 dakikaya (180 sn) yükselmiştir
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> authService.sendOtp(TEST_PHONE_3));
        assertEquals(429, ex.getStatusCode().value());
        int retryAfter = Integer.parseInt(ex.getHeaders().getFirst("Retry-After"));
        assertTrue(retryAfter > 60 && retryAfter <= 180, "3 yakılan kod sonrası eşik 3 dakikaya (180 sn) yükselmelidir (Fiili: " + retryAfter + ")");
    }

    @Test
    @DisplayName("T-008 / K1 & T-014 & T-014B Kanıtı: Kayıtlı ve kayıtsız numara aynı sayıda kodda aynı 429 bekleme süresini alır (Flaky-Free)")
    void testProgressiveDelay_RegisteredAndUnregisteredHaveIdenticalCooldown_K1Proof() {
        // Kayıtlı kullanıcı
        AppUser regUser = new AppUser(TEST_EMAIL, TEST_PHONE_1, "Kayıtlı", UserRole.TEACHER, UserStatus.ACTIVE);
        userRepository.save(regUser);

        // Her iki numaraya da son 1 saatte 1 kod üret
        otpCodeRepository.save(new OtpCode(UUID.randomUUID(), TEST_PHONE_1, "111111", LocalDateTime.now().plusMinutes(5)));
        otpCodeRepository.save(new OtpCode(UUID.randomUUID(), TEST_PHONE_2, "222222", LocalDateTime.now().plusMinutes(5)));

        ResponseStatusException exReg = assertThrows(ResponseStatusException.class, () -> authService.sendOtp(TEST_PHONE_1));
        ResponseStatusException exUnreg = assertThrows(ResponseStatusException.class, () -> authService.sendOtp(TEST_PHONE_2));

        assertEquals(429, exReg.getStatusCode().value());
        assertEquals(429, exUnreg.getStatusCode().value());
        assertTrue(exReg.getReason().matches("^Yeni bir kod istemek için lütfen \\d+ saniye bekleyin\\.$"), "Kayıtlı kullanıcı bekleme mesajı kalıba uymalıdır");
        assertTrue(exUnreg.getReason().matches("^Yeni bir kod istemek için lütfen \\d+ saniye bekleyin\\.$"), "Kayıtsız kullanıcı bekleme mesajı kalıba uymalıdır");

        int regRetry = Integer.parseInt(exReg.getHeaders().getFirst("Retry-After"));
        int unregRetry = Integer.parseInt(exUnreg.getHeaders().getFirst("Retry-After"));
        assertTrue(Math.abs(regRetry - unregRetry) <= 1, "Kayıtlı ve kayıtsız numara tolerans dahilinde aynı Retry-After değerini almalıdır (Reg: " + regRetry + ", Unreg: " + unregRetry + ")");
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
