package com.hankabakc.analyzepanel.infrastructure.persistence;

import com.hankabakc.analyzepanel.auth.entity.AppUser;
import com.hankabakc.analyzepanel.auth.enums.UserRole;
import com.hankabakc.analyzepanel.auth.enums.UserStatus;
import com.hankabakc.analyzepanel.auth.repository.AppUserRepository;
import com.hankabakc.analyzepanel.auth.service.PasswordGenerator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * DataInitializer: Uygulama ilk ayağa kalktığında sistem yöneticisi hesabını hazır hale getirir.
 * 
 * <p>Mühendislik Standartları:</p>
 * <ul>
 *   <li>T-009 / K6: Yeni yönetici oluşturulurken PasswordGenerator ile güvenli okunabilir şifre üretilir,
 *       BCrypt cost 12 ile hash'lenir ve must_change_password = true yazılır.</li>
 *   <li>Geliştirme kolaylığı için üretilen şifre yalnızca uygulama açılışında konsola bir kez yazdırılır.</li>
 * </ul>
 */
@Component
public class DataInitializer implements CommandLineRunner {

    private final AppUserRepository userRepository;
    private final PasswordGenerator passwordGenerator;
    private final PasswordEncoder passwordEncoder;

    @Value("${application.security.initial-admin-email:admin@admin.com}")
    private String adminEmail;

    @Value("${application.security.initial-admin-phone:0000000000}")
    private String adminPhone;

    public DataInitializer(AppUserRepository userRepository,
                           PasswordGenerator passwordGenerator,
                           PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordGenerator = passwordGenerator;
        this.passwordEncoder = passwordEncoder;
    }

    /**
     * run: Sistem yöneticisi hesabı yoksa oluşturur, varsa dokunmaz.
     */
    @Override
    @Transactional
    public void run(String... args) {
        if (userRepository.findByEmail(adminEmail).isPresent() || userRepository.findByPhoneNumber(adminPhone).isPresent()) {
            System.out.println(">> Sistem Yöneticisi zaten mevcut: " + adminEmail);
            return;
        }

        String rawPassword = passwordGenerator.generateReadablePassword();
        String encodedPassword = passwordEncoder.encode(rawPassword);

        AppUser admin = new AppUser(
            adminEmail,
            adminPhone,
            "Sistem Yöneticisi",
            UserRole.MANAGER,
            UserStatus.ACTIVE,
            null,
            encodedPassword,
            true // K6: İlk girişte şifre değiştirme zorunluluğu
        );
        
        userRepository.save(admin);
        System.out.println(">> Sistem Yöneticisi Başarıyla Hazırlandı: " + adminEmail);
        System.out.println(">> [YEREL GELİŞTİRME] İlk Yönetici Şifresi: " + rawPassword + " (must_change_password=true)");
    }
}
