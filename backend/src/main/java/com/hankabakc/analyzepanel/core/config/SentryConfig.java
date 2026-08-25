package com.hankabakc.analyzepanel.core.config;

import io.sentry.Sentry;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

/**
 * SentryConfig: Sentry SDK'sını uygulama açılışında başlatır.
 *
 * <p>Sentry'nin Spring Boot starter'ı (sentry-spring-boot-starter-jakarta 8.53.0)
 * Spring Boot 4 ile çalışmıyor - açılışta "Incompatible Spring Boot Version"
 * uyarısı verip {@code RestClientAutoConfiguration} sınıfını bulamadığı için
 * context'i düşürüyor. Bu yüzden çekirdek SDK kullanılıp başlatma burada elle
 * yapılır. Starter Boot 4'ü desteklediğinde bu sınıf silinebilir.</p>
 *
 * <p>Yakalanmayan istek hatalarının Sentry'ye gönderilmesi
 * {@link com.hankabakc.analyzepanel.core.exception.GlobalExceptionHandler}
 * içinde yapılır; o sınıf zaten bütün controller hatalarını görüyor.</p>
 */
@Configuration
public class SentryConfig {

    @Value("${sentry.dsn:}")
    private String dsn;

    @Value("${sentry.environment:local}")
    private String environment;

    @Value("${sentry.send-default-pii:false}")
    private boolean sendDefaultPii;

    @PostConstruct
    public void init() {
        if (dsn == null || dsn.isBlank()) {
            System.out.println(">> [SENTRY] DSN tanımlı değil, hata izleme kapalı.");
            return;
        }
        Sentry.init(options -> {
            options.setDsn(dsn);
            options.setEnvironment(environment);
            options.setSendDefaultPii(sendDefaultPii);
        });
        System.out.println(">> [SENTRY] Hata izleme aktif (environment=" + environment + ").");
    }
}
