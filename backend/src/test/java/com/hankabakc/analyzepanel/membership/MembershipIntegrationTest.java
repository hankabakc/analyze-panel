package com.hankabakc.analyzepanel.membership;

import com.hankabakc.analyzepanel.auth.dto.UserDto;
import com.hankabakc.analyzepanel.auth.entity.AppUser;
import com.hankabakc.analyzepanel.auth.enums.UserRole;
import com.hankabakc.analyzepanel.auth.enums.UserStatus;
import com.hankabakc.analyzepanel.auth.repository.AppUserRepository;
import com.hankabakc.analyzepanel.membership.dto.CreateUserRequest;
import com.hankabakc.analyzepanel.membership.service.MembershipService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * MembershipIntegrationTest: T-004 kapsamında yöneticinin kullanıcı oluşturma
 * süreçlerini, e-posta üretimini, rol/sınıf kontrollerini ve yetki sınırlarını
 * gerçek veritabanı üzerinde test eder.
 */
@SpringBootTest
public class MembershipIntegrationTest {

    @Autowired
    private MembershipService membershipService;

    @Autowired
    private AppUserRepository userRepository;

    private final String PHONE_T1 = "5551112233";
    private final String PHONE_T2 = "5551112244";
    private final String PHONE_S1 = "5551112255";
    private final String PHONE_S2 = "5551112266";

    @BeforeEach
    void setUp() {
        cleanup();
    }

    @AfterEach
    void tearDown() {
        cleanup();
    }

    private void cleanup() {
        userRepository.findByPhoneNumber(PHONE_T1).ifPresent(userRepository::delete);
        userRepository.findByPhoneNumber(PHONE_T2).ifPresent(userRepository::delete);
        userRepository.findByPhoneNumber(PHONE_S1).ifPresent(userRepository::delete);
        userRepository.findByPhoneNumber(PHONE_S2).ifPresent(userRepository::delete);

        userRepository.findAll().stream()
                .filter(u -> u.getEmail().startsWith("mehmet.demir") 
                          || u.getEmail().startsWith("ayse.ozturk") 
                          || u.getEmail().startsWith("sukru.cigdem"))
                .forEach(userRepository::delete);
    }

    @Test
    @DisplayName("T-004: Öğretmen oluşturulur -> ACTIVE doğar, sınıfı null kalır, e-posta otomatik üretilir")
    void testCreateTeacher_Success() {
        CreateUserRequest request = new CreateUserRequest(
                "Mehmet Demir",
                PHONE_T1,
                UserRole.TEACHER,
                "12-A" // Öğretmene gönderilse bile yutulmalı (K3)
        );

        UserDto created = membershipService.createUser(request);

        assertNotNull(created);
        assertEquals(UserRole.TEACHER, created.role());
        assertEquals(UserStatus.ACTIVE, created.status());
        assertNull(created.studentClass(), "Öğretmen oluşturulurken sınıf bilgisi null olmalıdır");
        assertEquals("mehmet.demir@analyzepanel.local", created.email());

        // Veritabanından doğrudan doğrula
        Optional<AppUser> userOpt = userRepository.findByPhoneNumber(PHONE_T1);
        assertTrue(userOpt.isPresent());
        assertEquals(UserStatus.ACTIVE, userOpt.get().getStatus());
        assertNull(userOpt.get().getStudentClass());
    }

    @Test
    @DisplayName("T-004: Aynı ad soyadla ikinci kullanıcı -> Çakışmasız ...2@analyzepanel.local e-postası üretilir")
    void testCreateUser_EmailCollisionHandling() {
        CreateUserRequest req1 = new CreateUserRequest(
                "Ayşe Öztürk",
                PHONE_S1,
                UserRole.STUDENT,
                "12-Fen"
        );
        UserDto u1 = membershipService.createUser(req1);
        assertEquals("ayse.ozturk@analyzepanel.local", u1.email());

        CreateUserRequest req2 = new CreateUserRequest(
                "Ayşe Öztürk",
                PHONE_S2,
                UserRole.STUDENT,
                "11-A"
        );
        UserDto u2 = membershipService.createUser(req2);
        assertEquals("ayse.ozturk2@analyzepanel.local", u2.email());
        assertEquals("11-A", u2.studentClass());
    }

    @Test
    @DisplayName("T-004: Türkçe karakterli isimler ASCII'ye doğru dönüştürülür")
    void testCreateUser_TurkishTransliteration() {
        CreateUserRequest request = new CreateUserRequest(
                "Şükrü Çiğdem İbrahim",
                PHONE_T2,
                UserRole.TEACHER,
                null
        );

        UserDto created = membershipService.createUser(request);
        assertEquals("sukru.cigdem.ibrahim@analyzepanel.local", created.email());
    }

    @Test
    @DisplayName("T-004 Güvenlik: MANAGER rolü ile kullanıcı oluşturma 400 ile reddedilir")
    void testCreateManager_Rejected() {
        CreateUserRequest request = new CreateUserRequest(
                "Hacker Manager",
                PHONE_T1,
                UserRole.MANAGER,
                null
        );

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                membershipService.createUser(request)
        );

        assertEquals(400, ex.getStatusCode().value());
        assertTrue(ex.getReason().contains("Yönetici rolünde kullanıcı oluşturulamaz"));
    }

    @Test
    @DisplayName("T-004: Aynı telefon numarasıyla ikinci kullanıcı 400 ile reddedilir")
    void testDuplicatePhone_Rejected() {
        CreateUserRequest req1 = new CreateUserRequest(
                "Öğrenci Bir",
                PHONE_S1,
                UserRole.STUDENT,
                "10-B"
        );
        membershipService.createUser(req1);

        CreateUserRequest req2 = new CreateUserRequest(
                "Öğrenci İki",
                PHONE_S1,
                UserRole.STUDENT,
                "11-C"
        );

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                membershipService.createUser(req2)
        );

        assertEquals(400, ex.getStatusCode().value());
        assertTrue(ex.getReason().contains("Bu telefon numarası zaten kayıtlı"));
    }

    @Test
    @DisplayName("T-004: Öğrenci için sınıf/şube girilmezse 400 ile reddedilir")
    void testStudentWithoutClass_Rejected() {
        CreateUserRequest request = new CreateUserRequest(
                "Sınıfsız Öğrenci",
                PHONE_S1,
                UserRole.STUDENT,
                "   "
        );

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                membershipService.createUser(request)
        );

        assertEquals(400, ex.getStatusCode().value());
        assertTrue(ex.getReason().contains("sınıf/şube bilgisi zorunludur"));
    }

    @Test
    @DisplayName("B-11 İş Kuralı: Öğretmen için studentClass gönderilse bile yok sayılır ve null kaydedilir")
    void testCreateTeacher_StudentClassExplicitlyIgnored() {
        CreateUserRequest request = new CreateUserRequest(
                "Mehmet Demir",
                PHONE_T1,
                UserRole.TEACHER,
                "12-Fen" // İstemci veya saldırgan sınıf alanı gönderdi
        );

        UserDto created = membershipService.createUser(request);

        assertNotNull(created);
        assertEquals(UserRole.TEACHER, created.role());
        assertNull(created.studentClass(), "Dönen UserDto içinde studentClass null olmalıdır");

        // Doğrudan veritabanı kaydını doğrula
        Optional<AppUser> userOpt = userRepository.findByPhoneNumber(PHONE_T1);
        assertTrue(userOpt.isPresent());
        assertNull(userOpt.get().getStudentClass(), "Veritabanındaki AppUser kaydında studentClass null olmalıdır");
    }
}
