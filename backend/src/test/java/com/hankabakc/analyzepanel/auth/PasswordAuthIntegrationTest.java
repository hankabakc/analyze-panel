package com.hankabakc.analyzepanel.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hankabakc.analyzepanel.auth.dto.ChangePasswordRequest;
import com.hankabakc.analyzepanel.auth.dto.LoginRequest;
import com.hankabakc.analyzepanel.auth.entity.AppUser;
import com.hankabakc.analyzepanel.auth.enums.UserRole;
import com.hankabakc.analyzepanel.auth.enums.UserStatus;
import com.hankabakc.analyzepanel.auth.repository.AppUserRepository;
import com.hankabakc.analyzepanel.auth.repository.RefreshTokenRepository;
import com.hankabakc.analyzepanel.auth.service.JwtService;
import com.hankabakc.analyzepanel.auth.service.MockPasswordBreachChecker;
import com.hankabakc.analyzepanel.auth.service.RefreshTokenService;
import com.hankabakc.analyzepanel.membership.dto.CreateUserRequest;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * PasswordAuthIntegrationTest: T-009 kapsamında e-posta + şifre ile giriş, zorunlu şifre değiştirme
 * kapısı, sızıntı kontrolü ve refresh token iptalini gerçek veritabanı ve HTTP MockMvc katmanında sınar.
 * 
 * <p>Mühendislik Standartları:</p>
 * <ul>
 *   <li>ENG-11 §1.1 & §1.2: BCrypt cost 12, kullanıcı sayımı engeli (aynı 401 mesajı).</li>
 *   <li>T-009 / K3: Sızıntı servisi hatasında toleranslı kabul (fail-open).</li>
 *   <li>T-009 / K5: must_change_password=true durumunda 403 kapısı (allowlist: me, change, logout).</li>
 *   <li>ENG-11 §2.4: Şifre değiştiğinde tüm refresh token'ların iptal edilmesi.</li>
 * </ul>
 */
@SpringBootTest
public class PasswordAuthIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AppUserRepository userRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private RefreshTokenService refreshTokenService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private MockPasswordBreachChecker breachChecker;

    private final String TEST_EMAIL = "sifre.test@analyzepanel.local";
    private final String TEST_PHONE = "5550009988";
    private final String RAW_PASSWORD = "InitialPassword123";

    private AppUser testUser;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .webAppContextSetup(context)
                .apply(springSecurity())
                .build();

        cleanup();

        testUser = new AppUser(
                TEST_EMAIL,
                TEST_PHONE,
                "Şifre Test Kullanıcısı",
                UserRole.MANAGER,
                UserStatus.ACTIVE,
                null,
                passwordEncoder.encode(RAW_PASSWORD),
                false
        );
        testUser = userRepository.saveAndFlush(testUser);
        breachChecker.setSimulateServiceError(false);
    }

    @AfterEach
    void tearDown() {
        cleanup();
        breachChecker.setSimulateServiceError(false);
    }

    private void cleanup() {
        userRepository.findByEmail(TEST_EMAIL).ifPresent(u -> {
            refreshTokenService.deleteByUserId(u);
            userRepository.delete(u);
        });
        userRepository.findByPhoneNumber(TEST_PHONE).ifPresent(u -> {
            refreshTokenService.deleteByUserId(u);
            userRepository.delete(u);
        });
        userRepository.findByPhoneNumber("5559991122").ifPresent(u -> {
            refreshTokenService.deleteByUserId(u);
            userRepository.delete(u);
        });
    }

    @Test
    @DisplayName("T-009 / K1: Doğru e-posta ve şifre ile giriş başarılı olur, JWT çerezleri yazılır")
    void testLogin_Success() throws Exception {
        LoginRequest loginRequest = new LoginRequest(TEST_EMAIL, RAW_PASSWORD, true);

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginRequest)))
                .andExpect(status().isOk())
                .andExpect(cookie().exists("access_token"))
                .andExpect(cookie().exists("refresh_token"))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.email").value(TEST_EMAIL))
                .andExpect(jsonPath("$.data.role").value("MANAGER"));
    }

    @Test
    @DisplayName("T-009: Yanlış şifre ile giriş 401 Unauthorized ve genel hata mesajı döner")
    void testLogin_WrongPassword_Returns401AndGenericMessage() throws Exception {
        LoginRequest loginRequest = new LoginRequest(TEST_EMAIL, "WrongPassword123", false);

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginRequest)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("E-posta veya şifre hatalı."));
    }

    @Test
    @DisplayName("T-009 / ENG-11 §1.2: Var olmayan e-posta ile giriş AYNI 401 ve AYNI genel mesajı döner (Enumeration Engeli)")
    void testLogin_NonExistentEmail_Returns401AndIdenticalMessage() throws Exception {
        LoginRequest loginRequest = new LoginRequest("olmayan.kullanici@analyzepanel.local", RAW_PASSWORD, false);

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginRequest)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("E-posta veya şifre hatalı."));
    }

    @Test
    @DisplayName("T-009 / K5: must_change_password=true olan kullanıcı korumalı uçlarda 403 alır; /auth/me ve /auth/password/change çalışır")
    void testMustChangePassword_Enforces403OnProtectedEndpoints() throws Exception {
        // Kullanıcıyı zorunlu şifre değişikliğine geçir
        testUser.setMustChangePassword(true);
        testUser = userRepository.saveAndFlush(testUser);

        String accessToken = jwtService.generateToken(testUser.getEmail());
        Cookie authCookie = new Cookie("access_token", accessToken);

        // 1. Korumalı yönetim ucuna istek -> 403 Forbidden dönmeli (K5)
        CreateUserRequest userReq = new CreateUserRequest("Öğrenci Test", "5559991122", UserRole.STUDENT, "9-A");
        mockMvc.perform(post("/api/v1/membership/users")
                        .with(csrf())
                        .cookie(authCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(userReq)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Devam etmek için şifrenizi değiştirmeniz gerekmektedir."));

        // 2. İzin listesindeki /auth/me -> 200 OK dönmeli ve mustChangePassword=true bildirmeli
        mockMvc.perform(get("/api/v1/auth/me")
                        .cookie(authCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.mustChangePassword").value(true));
    }

    @Test
    @DisplayName("T-009 / K2, K5, ENG-11 §2.4: Şifre değiştiğinde mustChangePassword temizlenir, eski refresh token'lar silinir ve koruma açılır")
    void testChangePassword_Success_ClearsFlagAndRevokesOldRefreshTokens() throws Exception {
        testUser.setMustChangePassword(true);
        testUser = userRepository.saveAndFlush(testUser);

        // Kullanıcıya bir refresh token üret
        String oldRefreshToken = refreshTokenService.createRefreshToken(testUser, true);
        assertTrue(refreshTokenRepository.findByToken(oldRefreshToken).isPresent());

        String accessToken = jwtService.generateToken(testUser.getEmail());
        Cookie authCookie = new Cookie("access_token", accessToken);

        String newPassword = "BrandNewSecurePassword2026";
        ChangePasswordRequest changeReq = new ChangePasswordRequest(RAW_PASSWORD, newPassword);

        // Şifre değiştirme çağrısı
        mockMvc.perform(post("/api/v1/auth/password/change")
                        .with(csrf())
                        .cookie(authCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(changeReq)))
                .andExpect(status().isOk())
                .andExpect(cookie().exists("refresh_token"))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.mustChangePassword").value(false));

        // Veritabanı teyidi: mustChangePassword=false olmalı ve şifre güncellenmeli
        AppUser freshUser = userRepository.findByEmail(TEST_EMAIL).orElseThrow();
        assertFalse(freshUser.isMustChangePassword());
        assertTrue(passwordEncoder.matches(newPassword, freshUser.getPassword()));

        // ENG-11 §2.4 Teyidi: Eski refresh token silinmiş olmalı
        assertTrue(refreshTokenRepository.findByToken(oldRefreshToken).isEmpty());

        // Koruma kapısı açılmış olmalı: yeni access token ile korumalı uç çağrılabilir
        String newAccessToken = jwtService.generateToken(freshUser.getEmail());
        Cookie newAuthCookie = new Cookie("access_token", newAccessToken);

        CreateUserRequest userReq = new CreateUserRequest("Öğrenci Test", "5559991122", UserRole.STUDENT, "9-A");
        mockMvc.perform(post("/api/v1/membership/users")
                        .with(csrf())
                        .cookie(newAuthCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(userReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        // Temizlik
        userRepository.findByPhoneNumber("5559991122").ifPresent(userRepository::delete);
    }

    @Test
    @DisplayName("T-009 / K2: 12 karakterden kısa şifre 400 Bad Request ile reddedilir")
    void testChangePassword_ShortPassword_Rejected() throws Exception {
        String accessToken = jwtService.generateToken(testUser.getEmail());
        Cookie authCookie = new Cookie("access_token", accessToken);

        ChangePasswordRequest changeReq = new ChangePasswordRequest(RAW_PASSWORD, "Short12345"); // 10 karakter

        mockMvc.perform(post("/api/v1/auth/password/change")
                        .with(csrf())
                        .cookie(authCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(changeReq)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("T-009 / K3: Sızdırılmış şifre reddedilir; sızıntı servisi hata verirse şifre kabul edilir (fail-open)")
    void testChangePassword_BreachedPassword_Rejected_And_FailOpenOnError() throws Exception {
        String accessToken = jwtService.generateToken(testUser.getEmail());
        Cookie authCookie = new Cookie("access_token", accessToken);

        // 1. Sızdırılmış şifre listesindeki şifre denenir -> 400 Bad Request dönmeli
        ChangePasswordRequest breachedReq = new ChangePasswordRequest(RAW_PASSWORD, "password123456");

        mockMvc.perform(post("/api/v1/auth/password/change")
                        .with(csrf())
                        .cookie(authCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(breachedReq)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Bu şifre daha önce sızdırılmış veri tabanlarında bulundu. Lütfen farklı ve güvenli bir şifre seçin."));

        // 2. K3 İspatı: Sızıntı servisi çökerse/hata verirse kullanıcı mağdur edilmez (fail-open)
        breachChecker.setSimulateServiceError(true);

        ChangePasswordRequest validReq = new ChangePasswordRequest(RAW_PASSWORD, "ValidPasswordButServiceIsDown2026");

        mockMvc.perform(post("/api/v1/auth/password/change")
                        .with(csrf())
                        .cookie(authCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }
}
