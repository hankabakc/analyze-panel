package com.hankabakc.analyzepanel.infrastructure.persistence;

import com.hankabakc.analyzepanel.auth.entity.AppUser;
import com.hankabakc.analyzepanel.auth.enums.UserRole;
import com.hankabakc.analyzepanel.auth.enums.UserStatus;
import com.hankabakc.analyzepanel.auth.repository.AppUserRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Component
public class DataInitializer implements CommandLineRunner {

    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @org.springframework.beans.factory.annotation.Value("${application.security.initial-admin-email}")
    private String adminEmail;

    @org.springframework.beans.factory.annotation.Value("${application.security.initial-admin-password}")
    private String adminPassword;

    public DataInitializer(AppUserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    /**
     * run: Sistem yöneticisi hesabı yoksa oluşturur, varsa dokunmaz.
     *
     * <p>Kayıt arama repository üzerinden yapılır; e-posta alanı PiiConverter ile
     * şifreli saklandığı için sorgu parametresi de aynı dönüşümden geçmelidir.
     * Native SQL ile düz metin arama hiçbir zaman eşleşmez ve ardından gelen
     * kayıt denemesi unique constraint'e çarpardı.</p>
     */
    @Override
    @Transactional
    public void run(String... args) {
        String adminPhone = "0000000000";

        if (userRepository.findByEmail(adminEmail).isPresent()) {
            System.out.println(">> Sistem Yöneticisi zaten mevcut: " + adminEmail);
            return;
        }

        AppUser admin = new AppUser(
            UUID.randomUUID(),
            adminEmail,
            adminPhone,
            "Sistem Yöneticisi",
            passwordEncoder.encode(adminPassword),
            UserRole.MANAGER,
            UserStatus.ACTIVE
        );
        
        userRepository.save(admin);
        System.out.println(">> Sistem Yöneticisi Başarıyla Hazırlandı: " + adminEmail);
    }
}
