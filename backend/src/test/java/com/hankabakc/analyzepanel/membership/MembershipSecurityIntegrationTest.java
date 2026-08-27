package com.hankabakc.analyzepanel.membership;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hankabakc.analyzepanel.auth.enums.UserRole;
import com.hankabakc.analyzepanel.auth.repository.AppUserRepository;
import com.hankabakc.analyzepanel.membership.dto.CreateUserRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * MembershipSecurityIntegrationTest: T-004B / B-10 bulgusu kapsamında
 * POST /api/v1/membership/users uç noktası üzerindeki @PreAuthorize("hasRole('MANAGER')")
 * rol kapısını ve yetki sınırlarını HTTP MockMvc katmanından test eder.
 * 
 * <p>Tasarım İlkeleri:</p>
 * <ul>
 *   <li>K1: @PreAuthorize bir proxy filtresi olduğu için controller seviyesinde sınanır.</li>
 *   <li>K2: Testler with(csrf()) ile CSRF token sağlayarak 403 sonucunun CSRF'ten değil
 *       kesinlikle rol yetersizliğinden kaynaklandığını garanti eder.</li>
 * </ul>
 */
@SpringBootTest
public class MembershipSecurityIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AppUserRepository userRepository;

    private static final String TEST_PHONE = "5551119988";

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .webAppContextSetup(context)
                .apply(springSecurity())
                .build();
        cleanup();
    }

    @AfterEach
    void tearDown() {
        cleanup();
    }

    private void cleanup() {
        userRepository.findByPhoneNumber(TEST_PHONE).ifPresent(userRepository::delete);
        userRepository.findAll().stream()
                .filter(u -> u.getEmail().startsWith("guvenlik.testi"))
                .forEach(userRepository::delete);
    }

    @Test
    @DisplayName("B-10 Rol Kapısı: TEACHER rolü ile POST /membership/users çağrısı 403 Forbidden ile engellenir")
    @WithMockUser(roles = "TEACHER")
    void testCreateUser_AsTeacher_ReturnsForbidden() throws Exception {
        CreateUserRequest request = new CreateUserRequest(
                "Güvenlik Testi Öğretmen",
                TEST_PHONE,
                UserRole.STUDENT,
                "10-A"
        );

        mockMvc.perform(post("/api/v1/membership/users")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("B-10 Rol Kapısı: STUDENT rolü ile POST /membership/users çağrısı 403 Forbidden ile engellenir")
    @WithMockUser(roles = "STUDENT")
    void testCreateUser_AsStudent_ReturnsForbidden() throws Exception {
        CreateUserRequest request = new CreateUserRequest(
                "Güvenlik Testi Öğrenci",
                TEST_PHONE,
                UserRole.STUDENT,
                "10-A"
        );

        mockMvc.perform(post("/api/v1/membership/users")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("B-10 / B-14 Rol Kapısı: Kimlik doğrulanmamış (anonim) istek 401 Unauthorized döner")
    void testCreateUser_Unauthenticated_ReturnsUnauthorized() throws Exception {
        CreateUserRequest request = new CreateUserRequest(
                "Anonim İstek",
                TEST_PHONE,
                UserRole.STUDENT,
                "10-A"
        );

        mockMvc.perform(post("/api/v1/membership/users")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Oturum bulunamadı veya süresi doldu."));
    }

    @Test
    @DisplayName("B-10 Mutlu Yol: MANAGER rolü ile POST /membership/users çağrısı 200 OK ile kullanıcı oluşturur")
    @WithMockUser(roles = "MANAGER")
    void testCreateUser_AsManager_Succeeds() throws Exception {
        CreateUserRequest request = new CreateUserRequest(
                "Güvenlik Testi Yönetici",
                TEST_PHONE,
                UserRole.TEACHER,
                null
        );

        mockMvc.perform(post("/api/v1/membership/users")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.user.role").value("TEACHER"))
                .andExpect(jsonPath("$.data.user.status").value("ACTIVE"))
                .andExpect(jsonPath("$.data.generatedPassword").isNotEmpty())
                .andExpect(jsonPath("$.data.user.password").doesNotExist());
    }
}
