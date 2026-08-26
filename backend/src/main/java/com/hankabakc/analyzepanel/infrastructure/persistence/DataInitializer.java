package com.hankabakc.analyzepanel.infrastructure.persistence;

import com.hankabakc.analyzepanel.auth.entity.AppUser;
import com.hankabakc.analyzepanel.auth.enums.UserRole;
import com.hankabakc.analyzepanel.auth.enums.UserStatus;
import com.hankabakc.analyzepanel.auth.repository.AppUserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * DataInitializer: Uygulama ilk ayağa kalktığında sistem yöneticisi hesabını hazır hale getirir.
 * T-001 Mimarisi: Yönetici hesabı şifresiz olarak oluşturulur ve telefon + SMS OTP ile giriş yapar.
 */
@Component
public class DataInitializer implements CommandLineRunner {

    private final AppUserRepository userRepository;

    @Value("${application.security.initial-admin-email:admin@admin.com}")
    private String adminEmail;

    @Value("${application.security.initial-admin-phone:0000000000}")
    private String adminPhone;

    public DataInitializer(AppUserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /**
     * run: Sistem yöneticisi hesabı yoksa oluşturur, varsa dokunmaz.
     *
     * <p>Kayıt arama repository üzerinden yapılır; e-posta alanı PiiConverter ile
     * şifreli saklandığı için sorgu parametresi de aynı dönüşümden geçer.</p>
     */
    @Override
    @Transactional
    public void run(String... args) {
        if (userRepository.findByEmail(adminEmail).isPresent()) {
            System.out.println(">> Sistem Yöneticisi zaten mevcut: " + adminEmail);
            return;
        }

        AppUser admin = new AppUser(
            UUID.randomUUID(),
            adminEmail,
            adminPhone,
            "Sistem Yöneticisi",
            UserRole.MANAGER,
            UserStatus.ACTIVE
        );
        
        userRepository.save(admin);
        System.out.println(">> Sistem Yöneticisi Başarıyla Hazırlandı: " + adminEmail);
    }
}
