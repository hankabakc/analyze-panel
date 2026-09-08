package com.hankabakc.analyzepanel.analysis;

import com.hankabakc.analyzepanel.analysis.entity.AnalysisReport;
import com.hankabakc.analyzepanel.analysis.repository.AnalysisReportRepository;
import com.hankabakc.analyzepanel.auth.entity.AppUser;
import com.hankabakc.analyzepanel.auth.enums.UserRole;
import com.hankabakc.analyzepanel.auth.enums.UserStatus;
import com.hankabakc.analyzepanel.auth.repository.AppUserRepository;
import com.hankabakc.analyzepanel.auth.service.RefreshTokenService;
import com.hankabakc.analyzepanel.core.audit.repository.AuditLogRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.hamcrest.Matchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * RankingIntegrationTest: T-038 ve T-038A kapsamında sıralama panosunu sınar.
 * 
 * <p>Mühendislik Standartları:</p>
 * <ul>
 *   <li>T-038A (Kullanıcı Kararı, 2026-09-08 / APP-03 §3 istisnası): Öğretmen ve yönetici
 *       sıralamada tüm öğrencilerin gerçek adlarını görür (eşleşme aranmaz).</li>
 *   <li>APP-02 §1: Öğrenci yalnızca kendi adını görür; diğer tüm öğrenciler sunucuda
 *       "1. Öğrenci" şeklinde maskelenir; yanıtta üçüncü şahıs PII yer almaz.</li>
 *   <li>T-013D/E: Testin ürettiği RANKING_VIEW denetim izleri zaman sınırlı olarak temizlenir.</li>
 * </ul>
 */
@SpringBootTest
public class RankingIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    private MockMvc mockMvc;

    @Autowired
    private AppUserRepository userRepository;

    @Autowired
    private AnalysisReportRepository reportRepository;

    @Autowired
    private RefreshTokenService refreshTokenService;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private TransactionTemplate transactionTemplate;

    private static final String S1_EMAIL = "s1.rank.test@analyzepanel.local";
    private static final String S2_EMAIL = "s2.rank.test@analyzepanel.local";
    private static final String TEACHER_EMAIL = "teacher.rank.test@analyzepanel.local";
    private static final String MANAGER_EMAIL = "manager.rank.test@analyzepanel.local";

    private AppUser student1;
    private AppUser student2;
    private AppUser teacher;
    private AppUser manager;

    private final List<UUID> createdReportIds = new CopyOnWriteArrayList<>();
    private final List<UUID> createdUserIds = new CopyOnWriteArrayList<>();

    private LocalDateTime testStartTime;

    @BeforeEach
    void setUp() {
        testStartTime = LocalDateTime.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        mockMvc = MockMvcBuilders
                .webAppContextSetup(context)
                .apply(springSecurity())
                .build();

        cleanup();

        // 1. Öğrenciler oluşturulur
        student1 = new AppUser(S1_EMAIL, "5551001122", "Ali Demir", UserRole.STUDENT, UserStatus.ACTIVE, 8, "$2a$12$...", false);
        student1 = userRepository.save(student1);
        createdUserIds.add(student1.getId());

        student2 = new AppUser(S2_EMAIL, "5551002233", "Ayşe Çelik", UserRole.STUDENT, UserStatus.ACTIVE, 8, "$2a$12$...", false);
        student2 = userRepository.save(student2);
        createdUserIds.add(student2.getId());

        // 2. Öğretmen ve Yönetici oluşturulur (Öğretmen hiçbir öğrenciyle eşleştirilmez!)
        teacher = new AppUser(TEACHER_EMAIL, "5551003344", "Mehmet Hoca", UserRole.TEACHER, UserStatus.ACTIVE, null, "$2a$12$...", false);
        teacher = userRepository.save(teacher);
        createdUserIds.add(teacher.getId());

        manager = new AppUser(MANAGER_EMAIL, "5551004455", "Zeynep Müdür", UserRole.MANAGER, UserStatus.ACTIVE, null, "$2a$12$...", false);
        manager = userRepository.save(manager);
        createdUserIds.add(manager.getId());

        // 3. Onaylı deneme raporları ve sınav özetleri eklenir
        createReportWithExam(student1.getId(), "Ali Deneme 1", 85.50);
        createReportWithExam(student2.getId(), "Ayşe Deneme 1", 75.00);
    }

    private void createReportWithExam(UUID studentId, String examName, double totalScore) {
        AnalysisReport report = new AnalysisReport(UUID.randomUUID(), studentId, "karne.pdf", examName, 1);
        report.setStatus("APPROVED");
        report = reportRepository.save(report);
        createdReportIds.add(report.getId());

        UUID reportId = report.getId();
        transactionTemplate.execute(status -> {
            entityManager.createNativeQuery(
                    "INSERT INTO exam_summaries (id, report_id, exam_name, exam_date, total_score) VALUES (:id, :rid, :name, :date, :score)")
                    .setParameter("id", UUID.randomUUID())
                    .setParameter("rid", reportId)
                    .setParameter("name", examName)
                    .setParameter("date", LocalDate.now())
                    .setParameter("score", totalScore)
                    .executeUpdate();
            return null;
        });
    }

    @AfterEach
    void tearDown() {
        cleanup();
    }

    private void cleanup() {
        if (testStartTime != null) {
            auditLogRepository.deleteByUserEmailAndTimestampGreaterThanEqual(S1_EMAIL, testStartTime);
            auditLogRepository.deleteByUserEmailAndTimestampGreaterThanEqual(S2_EMAIL, testStartTime);
            auditLogRepository.deleteByUserEmailAndTimestampGreaterThanEqual(TEACHER_EMAIL, testStartTime);
            auditLogRepository.deleteByUserEmailAndTimestampGreaterThanEqual(MANAGER_EMAIL, testStartTime);
        }

        for (UUID reportId : createdReportIds) {
            reportRepository.findById(reportId).ifPresent(reportRepository::delete);
        }
        createdReportIds.clear();

        for (UUID userId : createdUserIds) {
            userRepository.findById(userId).ifPresent(u -> {
                refreshTokenService.deleteByUserId(u);
                userRepository.delete(u);
            });
        }
        createdUserIds.clear();

        userRepository.findByEmail(S1_EMAIL).ifPresent(u -> { refreshTokenService.deleteByUserId(u); userRepository.delete(u); });
        userRepository.findByEmail(S2_EMAIL).ifPresent(u -> { refreshTokenService.deleteByUserId(u); userRepository.delete(u); });
        userRepository.findByEmail(TEACHER_EMAIL).ifPresent(u -> { refreshTokenService.deleteByUserId(u); userRepository.delete(u); });
        userRepository.findByEmail(MANAGER_EMAIL).ifPresent(u -> { refreshTokenService.deleteByUserId(u); userRepository.delete(u); });
    }

    @Test
    @DisplayName("T-038A: Eşleşmesi olmayan öğretmen sıralamada tüm öğrencilerin gerçek adlarını görür")
    @WithMockUser(username = TEACHER_EMAIL, roles = "TEACHER")
    void testRanking_AsTeacher_Unpaired_SeesAllRealNames() throws Exception {
        mockMvc.perform(get("/api/v1/analysis/ranking").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data", hasSize(greaterThanOrEqualTo(2))))
                .andExpect(jsonPath("$.data[?(@.displayName == 'Ali Demir')]").exists())
                .andExpect(jsonPath("$.data[?(@.displayName == 'Ayşe Çelik')]").exists())
                .andExpect(jsonPath("$.data[*].displayName", not(hasItem(containsString(". Öğrenci")))));
    }

    @Test
    @DisplayName("T-038 / T-038A: Öğrenci yalnızca kendi adını görür, diğerleri maskelidir ve yanıtta PII yoktur")
    @WithMockUser(username = S2_EMAIL, roles = "STUDENT")
    void testRanking_AsStudent_SeesOnlyOwnName_OthersMasked_NoPii() throws Exception {
        var result = mockMvc.perform(get("/api/v1/analysis/ranking").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data", hasSize(greaterThanOrEqualTo(2))))
                // Kendi adı açık ve isSelf = true
                .andExpect(jsonPath("$.data[?(@.displayName == 'Ayşe Çelik' && @.isSelf == true)]").exists())
                // Başka öğrencinin gerçek adı (Ali Demir) displayName olarak görünmez
                .andExpect(jsonPath("$.data[?(@.displayName == 'Ali Demir')]").doesNotExist())
                // En az bir maskeli öğrenci bulunur
                .andExpect(jsonPath("$.data[*].displayName", hasItem(containsString(". Öğrenci"))))
                .andReturn();

        String rawJson = result.getResponse().getContentAsString();
        // APP-02 §1 & APP-01 §2.2: Yanıtta başka öğrencinin gerçek adı, ID'si veya iletişim bilgisi ASLA bulunmamalıdır
        org.junit.jupiter.api.Assertions.assertFalse(rawJson.contains("Ali Demir"),
                "Öğrenci yanıtında başka öğrencinin gerçek adı kesinlikle bulunmamalıdır");
        org.junit.jupiter.api.Assertions.assertFalse(rawJson.contains(student1.getId().toString()),
                "Öğrenci yanıtında başka öğrencinin ID'si kesinlikle bulunmamalıdır");
        org.junit.jupiter.api.Assertions.assertFalse(rawJson.contains("5551001122"),
                "Öğrenci yanıtında başka öğrencinin telefonu kesinlikle bulunmamalıdır");
        org.junit.jupiter.api.Assertions.assertFalse(rawJson.contains(S1_EMAIL),
                "Öğrenci yanıtında başka öğrencinin e-postası kesinlikle bulunmamalıdır");
    }

    @Test
    @DisplayName("T-038A: Yönetici sıralamada tüm öğrencilerin gerçek adlarını görür")
    @WithMockUser(username = MANAGER_EMAIL, roles = "MANAGER")
    void testRanking_AsManager_SeesAllRealNames() throws Exception {
        mockMvc.perform(get("/api/v1/analysis/ranking").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data", hasSize(greaterThanOrEqualTo(2))))
                .andExpect(jsonPath("$.data[?(@.displayName == 'Ali Demir')]").exists())
                .andExpect(jsonPath("$.data[?(@.displayName == 'Ayşe Çelik')]").exists())
                .andExpect(jsonPath("$.data[*].displayName", not(hasItem(containsString(". Öğrenci")))));
    }
}
