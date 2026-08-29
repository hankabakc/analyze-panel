package com.hankabakc.analyzepanel.membership.service;

import com.hankabakc.analyzepanel.auth.dto.UserDto;
import com.hankabakc.analyzepanel.auth.entity.AppUser;
import com.hankabakc.analyzepanel.auth.enums.UserRole;
import com.hankabakc.analyzepanel.auth.enums.UserStatus;
import com.hankabakc.analyzepanel.auth.repository.AppUserRepository;
import com.hankabakc.analyzepanel.auth.service.PasswordGenerator;
import com.hankabakc.analyzepanel.membership.dto.CreateUserRequest;
import com.hankabakc.analyzepanel.membership.dto.CreatedUserResponse;
import com.hankabakc.analyzepanel.membership.dto.PairingRequest;
import jakarta.persistence.EntityManager;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.hankabakc.analyzepanel.auth.service.RefreshTokenService;
import com.hankabakc.analyzepanel.membership.dto.ResetPasswordResponse;

import java.util.List;
import java.util.UUID;

/**
 * MembershipService: Üyelik süreçlerini, kullanıcı oluşturma/onay süreçlerini ve 
 * hiyerarşik (öğretmen-öğrenci) eşleşmeleri yöneten servis katmanıdır.
 */
@Service
public class MembershipService {

    private final AppUserRepository userRepository;
    private final EntityManager entityManager;
    private final GeneratedEmailFactory generatedEmailFactory;
    private final PasswordGenerator passwordGenerator;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokenService;

    /**
     * Constructor Injection: Gerekli bağımlılıklar enjekte edilir (Pure Java).
     */
    public MembershipService(
            AppUserRepository userRepository, 
            EntityManager entityManager,
            GeneratedEmailFactory generatedEmailFactory,
            PasswordGenerator passwordGenerator,
            PasswordEncoder passwordEncoder,
            RefreshTokenService refreshTokenService
    ) {
        this.userRepository = userRepository;
        this.entityManager = entityManager;
        this.generatedEmailFactory = generatedEmailFactory;
        this.passwordGenerator = passwordGenerator;
        this.passwordEncoder = passwordEncoder;
        this.refreshTokenService = refreshTokenService;
    }

    /**
     * createUser: Yöneticinin yeni bir öğretmen veya öğrenci hesabı oluşturmasını sağlar (T-010).
     * 
     * <p>İş Kuralları (T-010 / K1-K6):</p>
     * <ul>
     *   <li>K1: Telefon numarası isteğe bağlıdır; boş veya boşluklu ise null kaydedilir.</li>
     *   <li>K2: Benzersizlik denetimi yalnızca telefon numarası doluysa yapılır.</li>
     *   <li>K3: Sunucu PasswordGenerator ile 12 karakterlik güvenli ilk şifre üretir ve yalnızca bu yanıtta döner.</li>
     *   <li>K4: Şifre loga yazılmaz; veritabanında yalnızca BCrypt cost 12 hash olarak saklanır.</li>
     *   <li>K5: Yeni kullanıcı must_change_password = true olarak açılır.</li>
     *   <li>K6: E-posta ad soyaddan otomatik üretilir.</li>
     * </ul>
     * 
     * @param request Yeni kullanıcı istek parametreleri
     * @return Oluşturulan kullanıcının CreatedUserResponse nesnesi
     */
    @Transactional
    public CreatedUserResponse createUser(CreateUserRequest request) {
        // Yönetici rolü yaratılamaz (Güvenlik / Yetki yükseltme engeli)
        if (request.role() == UserRole.MANAGER) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Yönetici rolünde kullanıcı oluşturulamaz.");
        }

        // K1 & K2: Telefon numarası temizliği ve benzersizlik kontrolü
        String cleanPhone = (request.phoneNumber() == null || request.phoneNumber().isBlank()) 
                ? null 
                : request.phoneNumber().trim();

        if (cleanPhone != null && userRepository.findByPhoneNumber(cleanPhone).isPresent()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bu telefon numarası zaten kayıtlı.");
        }

        // Sınıf seviyesi denetimi (T-016: Yalnızca öğrenci için zorunlu ve 5-12 arası olmalıdır)
        Integer grade = null;
        if (request.role() == UserRole.STUDENT) {
            if (request.grade() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Öğrenci için sınıf seviyesi seçilmelidir.");
            }
            if (request.grade() < 5 || request.grade() > 12) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Sınıf seviyesi 5 ile 12 arasında olmalıdır.");
            }
            grade = request.grade();
        }

        // K6: Otomatik iç kimlik e-postası üretimi
        String generatedEmail = generatedEmailFactory.generateUniqueEmail(request.fullName());

        // K3, K4, K5: Şifre üretimi, BCrypt hashleme ve mustChangePassword = true ataması
        String rawPassword = passwordGenerator.generateReadablePassword();
        String encodedPassword = passwordEncoder.encode(rawPassword);

        AppUser user = new AppUser(
            generatedEmail,
            cleanPhone,
            request.fullName().trim(),
            request.role(),
            UserStatus.ACTIVE,
            grade,
            encodedPassword,
            true
        );

        user = userRepository.save(user);

        UserDto userDto = new UserDto(
            user.getId(),
            user.getEmail(),
            user.getFullName(),
            user.getRole(),
            user.getStatus(),
            user.getGrade(),
            user.isMustChangePassword()
        );

        return new CreatedUserResponse(userDto, rawPassword);
    }

    /**
     * getPendingUsers: Onay bekleyen tüm kullanıcı başvurularını getirir.
     */
    @Transactional(readOnly = true)
    public List<UserDto> getPendingUsers() {
        return userRepository.findAllByStatus(UserStatus.PENDING).stream()
                .map(u -> new UserDto(u.getId(), u.getEmail(), u.getFullName(), u.getRole(), u.getStatus(), u.getGrade(), u.isMustChangePassword()))
                .toList();
    }

    /**
     * getActiveTeachers: Sistemdeki onaylanmış (ACTIVE) tüm eğitmenleri getirir.
     * Eşleştirme merkezinde seçim yapmak için kullanılır.
     */
    @Transactional(readOnly = true)
    public List<UserDto> getActiveTeachers() {
        return userRepository.findAllByRoleAndStatus(UserRole.TEACHER, UserStatus.ACTIVE).stream()
                .map(u -> new UserDto(u.getId(), u.getEmail(), u.getFullName(), u.getRole(), u.getStatus(), u.getGrade(), u.isMustChangePassword()))
                .toList();
    }

    /**
     * getActiveStudents: Sistemdeki onaylanmış (ACTIVE) tüm öğrencileri getirir.
     * Genel bakışta ve kullanıcı yönetiminde kullanılır.
     */
    @Transactional(readOnly = true)
    public List<UserDto> getActiveStudents() {
        return userRepository.findAllByRoleAndStatus(UserRole.STUDENT, UserStatus.ACTIVE).stream()
                .map(u -> new UserDto(u.getId(), u.getEmail(), u.getFullName(), u.getRole(), u.getStatus(), u.getGrade(), u.isMustChangePassword()))
                .toList();
    }

    /**
     * getUnpairedStudents: Sistemde kayıtlı olan ve henüz hiçbir eğitmenle eşleştirilmemiş aktif öğrencileri getirir (T-021).
     * Eşleştirme merkezinde yalnızca eşleşmeye uygun öğrencileri listelemek için kullanılır.
     */
    @Transactional(readOnly = true)
    @SuppressWarnings("unchecked")
    public List<UserDto> getUnpairedStudents() {
        List<AppUser> users = entityManager.createNativeQuery(
                "SELECT u.* FROM app_users u " +
                "WHERE u.role = 'STUDENT' AND u.status = 'ACTIVE' " +
                "AND u.id NOT IN (SELECT student_id FROM student_teacher_pairings)", AppUser.class)
                .getResultList();

        return users.stream()
                .map(u -> new UserDto(u.getId(), u.getEmail(), u.getFullName(), u.getRole(), u.getStatus(), u.getGrade(), u.isMustChangePassword()))
                .toList();
    }

    /**
     * updateUserStatus: Bir kullanıcının durumunu günceller (Onayla/Reddet).
     */
    @Transactional
    public void updateUserStatus(UUID userId, UserStatus newStatus) {
        AppUser user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Kullanıcı bulunamadı."));
        
        user.setStatus(newStatus);
        userRepository.save(user);
    }

    /**
     * getStudentsOfTeacher: Belirli bir öğretmene atanmış olan tüm öğrencileri listeler.
     * Native Query ile hiyerarşi tablosu (pairings) ve kullanıcı tablosu join edilir.
     */
    @Transactional(readOnly = true)
    @SuppressWarnings("unchecked")
    public List<UserDto> getStudentsOfTeacher(UUID teacherId) {
        List<AppUser> users = entityManager.createNativeQuery(
                "SELECT u.* FROM app_users u " +
                "JOIN student_teacher_pairings p ON u.id = p.student_id " +
                "WHERE p.teacher_id = :tId", AppUser.class)
                .setParameter("tId", teacherId)
                .getResultList();
        
        return users.stream()
                .map(u -> new UserDto(u.getId(), u.getEmail(), u.getFullName(), u.getRole(), u.getStatus(), u.getGrade(), u.isMustChangePassword()))
                .toList();
    }

    /**
     * getTeachersOfStudent: Belirli bir öğrenciye atanmış olan tüm öğretmenleri listeler.
     */
    @Transactional(readOnly = true)
    @SuppressWarnings("unchecked")
    public List<UserDto> getTeachersOfStudent(UUID studentId) {
        List<AppUser> users = entityManager.createNativeQuery(
                "SELECT u.* FROM app_users u " +
                "JOIN student_teacher_pairings p ON u.id = p.teacher_id " +
                "WHERE p.student_id = :sId", AppUser.class)
                .setParameter("sId", studentId)
                .getResultList();

        return users.stream()
                .map(u -> new UserDto(u.getId(), u.getEmail(), u.getFullName(), u.getRole(), u.getStatus(), u.getGrade(), u.isMustChangePassword()))
                .toList();
    }

    /**
     * pairStudentWithTeacher: Bir öğrenciyi bir öğretmenle eşleştirir (T-021).
     * 
     * <p>İş ve Güvenlik Kuralları (APP-01 §2.1, ENG-03 §1.1):</p>
     * <ul>
     *   <li>1. Girdi kimliklerinin varlığı doğrulanır (404 NOT_FOUND).</li>
     *   <li>2. Kullanıcıların rolleri denetlenir (öğrenci STUDENT, eğitmen TEACHER olmalıdır; 400 BAD_REQUEST).</li>
     *   <li>3. Öğrencinin zaten bir eşleşmesi varsa işlem reddedilir (400 BAD_REQUEST, "Bu öğrenci zaten bir eğitmenle eşleştirilmiş.").</li>
     *   <li>4. ON CONFLICT DO NOTHING kaldırılarak doğrudan INSERT yapılır; veritabanındaki UNIQUE kısıtı ile de çift katmanlı korunur.</li>
     * </ul>
     */
    @Transactional
    public void pairStudentWithTeacher(PairingRequest request) {
        if (request == null || request.studentId() == null || request.teacherId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Öğrenci ve eğitmen kimliği zorunludur.");
        }

        AppUser student = userRepository.findById(request.studentId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Öğrenci bulunamadı."));
        
        AppUser teacher = userRepository.findById(request.teacherId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Öğretmen bulunamadı."));

        if (student.getRole() != UserRole.STUDENT) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Eşleştirilecek kullanıcı bir öğrenci olmalıdır.");
        }
        if (teacher.getRole() != UserRole.TEACHER) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Eşleştirilecek hedef kullanıcı bir öğretmen olmalıdır.");
        }

        // T-021: Öğrenci zaten bir eğitmenle eşleşmiş mi kontrol edilir (öğrenci başına tek öğretmen)
        Number count = (Number) entityManager.createNativeQuery(
                "SELECT COUNT(*) FROM student_teacher_pairings WHERE student_id = :sId")
                .setParameter("sId", student.getId())
                .getSingleResult();

        if (count.longValue() > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bu öğrenci zaten bir eğitmenle eşleştirilmiş.");
        }

        entityManager.createNativeQuery(
                "INSERT INTO student_teacher_pairings (student_id, teacher_id) VALUES (:sId, :tId)")
                .setParameter("sId", student.getId())
                .setParameter("tId", teacher.getId())
                .executeUpdate();
    }

    /**
     * isTeacherOfStudent: Bir öğretmenin belirli bir öğrenciye erişim yetkisi olup olmadığını kontrol eder.
     * Güvenlik (IDOR) kontrolleri için kullanılır.
     */
    @Transactional(readOnly = true)
    public boolean isTeacherOfStudent(UUID teacherId, UUID studentId) {
        Long count = (Long) entityManager.createNativeQuery(
                "SELECT COUNT(*) FROM student_teacher_pairings " +
                "WHERE teacher_id = :tId AND student_id = :sId")
                .setParameter("tId", teacherId)
                .setParameter("sId", studentId)
                .getSingleResult();
        return count > 0;
    }

    /**
     * resetUserPassword: Yöneticinin bir öğretmen veya öğrenci için yeni geçici şifre üretmesini sağlar (T-013).
     * 
     * <p>Güvenlik ve Mühendislik Kuralları (ENG-11 §1.1, §2.4, §3.1 / APP-01 §2.1, §2.2):</p>
     * <ul>
     *   <li>1. Hedef kullanıcı yoksa 404 NOT_FOUND döner.</li>
     *   <li>2. Hedef kullanıcı MANAGER rolündeyse 400 BAD_REQUEST ile işlem reddedilir (Yetki devralma engeli).</li>
     *   <li>3. PasswordGenerator ile en az 12 karakterlik güvenli şifre üretilir ve BCrypt cost 12 ile hash'lenir.</li>
     *   <li>4. mustChangePassword = true olarak ayarlanır (kullanıcı ilk girişte şifre değiştirmek zorundadır).</li>
     *   <li>5. ENG-11 §2.4: Kullanıcının tüm açık oturumları (refresh tokens) derhal sonlandırılır.</li>
     *   <li>6. Şifre loga yazılmaz; yalnızca bu metodun tek seferlik yanıtında (ResetPasswordResponse) döner.</li>
     * </ul>
     * 
     * @param userId Şifresi sıfırlanacak kullanıcının benzersiz kimliği
     * @return Yeni şifre ve kullanıcı DTO'sunu içeren ResetPasswordResponse
     */
    @Transactional
    public ResetPasswordResponse resetUserPassword(UUID userId) {
        AppUser user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Kullanıcı bulunamadı."));

        // Yönetici şifresi bu panelden sıfırlanamaz (Güvenlik / Yetki devralma engeli)
        if (user.getRole() == UserRole.MANAGER) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Yönetici hesabı için şifre sıfırlanamaz.");
        }

        // K3, K4: Güvenli şifre üretimi ve BCrypt hashleme
        String rawPassword = passwordGenerator.generateReadablePassword();
        user.setPassword(passwordEncoder.encode(rawPassword));
        user.setMustChangePassword(true);
        user.setCredentialsInvalidatedAt(java.time.Instant.now());
        userRepository.save(user);

        // ENG-11 §2.4: Tüm aktif ve eski refresh token oturumlarını düşür
        refreshTokenService.deleteByUserId(user);

        UserDto userDto = new UserDto(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getRole(),
                user.getStatus(),
                user.getGrade(),
                user.isMustChangePassword()
        );

        return new ResetPasswordResponse(userDto, rawPassword);
    }
}
