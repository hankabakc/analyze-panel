# 🛡️ CI/CD Kalite Kapısı ve Dal Koruma (Branch Protection) Rehberi

Bu belge, **AnalyzePanel** projesinin GitHub üzerinde güvenli, sürdürülebilir ve kurumsal standartlarda yönetilmesini sağlayan Sürekli Entegrasyon (CI) hattını, ana dal (`main`) koruma kurallarını ve güvenlik disiplinini açıklar (T-078 / S-027).

---

## 1. CI Kalite Kapısı Mimarisi (`.github/workflows/ci.yml`)

Depoya gönderilen her `push` ve açılan her `pull_request` (PR) için GitHub Actions üzerinde 5 paralel iş çalıştırılır. Tüm kontroller yeşil olmadan `main` dalına kod birleştirilemez:

```
                          ┌─── [1] Backend Testleri (Java 25 & PostgreSQL 17)
                          ├─── [2] Frontend Testleri ve Linting (Node 22)
[Pull Request / Push] ─── ├─── [3] Migrasyon Değişmezlik Denetimi (ENG-08 §3.2)
                          ├─── [4] Statik Sır Taraması (Gitleaks)
                          └─── [5] Docker Üretim İmajları Derleme Kontrolü
```

### 1.1. İş Akışları ve Sorumlulukları

| İş Adı | Ortam / Teknoloji | Yapılan Kontroller | Başarısızlık Kriteri |
| :--- | :--- | :--- | :--- |
| **`backend-test`** | `ubuntu-latest`, Temurin JDK 25, PostgreSQL 17 Service Container | `./mvnw clean test -B` | Herhangi bir birim/entegrasyon testinin başarısız olması, derleme hatası veya Flyway migrasyon uyumsuzluğu. |
| **`frontend-test`** | `ubuntu-latest`, Node.js 22 | `npm ci`, `npm run lint`, `npm test`, `npm run build` | ESLint kural ihlalleri, başarısız Vitest testleri veya Vite paket derleme (build) hataları. |
| **`migration-immutability-check`** | `ubuntu-latest`, Git Diff | Git geçmişi üzerinde `backend/src/main/resources/db/migration/V*.sql` dosyalarını tarar | Uygulanmış bir `V*.sql` dosyasının değiştirilmesi (`M`), silinmesi (`D`) veya yeniden adlandırılması (`R`). |
| **`gitleaks-secret-scan`** | `ubuntu-latest`, Gitleaks Action v2, `.gitleaks.toml` | Tüm kaynak kod ve git geçmişinde API anahtarları, şifreler, özel anahtarlar tarar | İzinli liste (allowlist) dışındaki gerçek bir sırrın/parolanın koda gömülü olması. |
| **`docker-build-check`** | `ubuntu-latest`, Docker Buildx | `docker compose -f docker-compose.prod.yml build` | Backend veya Frontend çok aşamalı (multi-stage) Docker imajlarının derlenememesi. |

---

## 2. GitHub Ana Dal (`main`) Koruma Kuralları

GitHub web arayüzünde (`Settings -> Branches -> Add branch protection rule` veya `Rulesets`) `main` dalı için aşağıdaki kuralların etkinleştirilmesi zorunludur:

### 2.1. Temel Koruma Politikaları
1. **Require a pull request before merging (Doğrudan Push Yasağı):**
   - `main` dalına doğrudan `git push` yapılamaz. Tüm değişiklikler bir dal (branch) üzerinden Pull Request açılarak sunulmalıdır.
2. **Require approvals (Gözden Geçirme Zorunluluğu):**
   - En az 1 yetkili geliştirici/kod incelemecisi onayı olmadan birleştirme yapılamaz.
3. **Dismiss stale pull request approvals when new commits are pushed:**
   - Onay verildikten sonra yeni bir commit atılırsa onay düşer ve yeniden onay gerekir.
4. **Require status checks to pass before merging (CI Zorunluluğu):**
   - Aşağıdaki 5 kontrol "Required" (Zorunlu) olarak işaretlenmelidir:
     - `Backend Testleri (Java 25 & PostgreSQL 17)`
     - `Frontend Testleri ve Linting (Node 22)`
     - `Migrasyon Değişmezlik Denetimi (ENG-08 §3.2)`
     - `Statik Sır ve Güvenlik Taraması (Gitleaks)`
     - `Docker Üretim İmajlarının Derleme Kontrolü`
5. **Require branches to be up to date before merging:**
   - PR dalı, `main` dalının en güncel halini içermelidir (Outdated dallar birleştirilemez).
6. **Do not allow force pushes (Force Push Yasağı):**
   - `git push --force` engellenir; git commit geçmişi silinemez/ezilemez.
7. **Do not allow deletions (Dal Silme Yasağı):**
   - `main` dalının silinmesi engellenir.

---

## 3. Veritabanı Migrasyon Değişmezliği (ENG-08 §3.2)

### 3.1. Kuralın Amacı ve V34 Dersi
Flyway migrasyonlarında `V<sürüm>__<açıklama>.sql` dosyaları bir kez çalıştırıldığında veritabanındaki `flyway_schema_history` tablosuna CRC32 checksum değeriyle kaydedilir. 

- **Asla Yapılmaması Gereken:** Daha önce canlıya veya çalışma ortamına girmiş bir `V*.sql` dosyasının içeriğini düzenlemek. Dosya içeriği değiştiğinde Flyway `Migration checksum mismatch` hatası fırlatır ve sistem ayağa kalkmaz.
- **Kanonik Çözüm:** Şema veya başlangıç verisinde bir düzeltme gerektiğinde mevcut dosyalara dokunulmaz; yeni bir migrasyon dosyası oluşturulur (Örn: `V35__fix_audit_log_user_id.sql`).
- **Geliştirme Ortamı Ayarı:** `application.properties` dosyasında `spring.flyway.repair-on-migrate=false` kuralı geçerlidir. Checksum hataları sessizce yamanmaz; geliştirici hatayı ilk anda yerelde görür.

---

## 4. Hassas Veri ve Sır Yönetimi Rehberi

Proje genelinde **Nükleer Zırh** güvenlik prensipleri gereğince kaynak koda şifre, gizli anahtar veya API anahtarı yazılamaz.

### 4.1. Canlı Ortam Değişkenleri (Environment Secrets)

Canlı sunucuda (veya GitHub Actions Deploy aşamasında) aşağıdaki değişkenler ortam değişkeni veya `.env` üzerinden beslenmelidir:

| Değişken Adı | Gereksinim | Açıklama |
| :--- | :--- | :--- |
| `DB_PASSWORD` | Güçlü parola | PostgreSQL veritabanı parolası |
| `APPLICATION_SECURITY_JWT_SECRET_KEY` | En az 64 karakter (512-bit, HS512) | JWT imzalama gizli anahtarı |
| `PII_ENCRYPTION_KEY` | Tam 32 karakter (256-bit) | AES-256 hassas veri şifreleme anahtarı |
| `INITIAL_ADMIN_EMAIL` | Geçerli e-posta (`admin@admin.com` YASAK) | İlk yönetici kullanıcısının e-posta adresi |
| `APP_CORS_ORIGINS` | URL listesi | İzin verilen frontend alan adları |
| `SENTRY_DSN` | URL | Hata izleme DSN adresi |

### 4.2. Gitleaks İstisna Yönetimi (`.gitleaks.toml`)
Birim testlerinde kullanılan sahte anahtarlar veya örnek dokümantasyon dosyaları `.gitleaks.toml` allowlist yapılandırmasında açıkça hariç tutulmuştur. Yeni bir test anahtarı eklendiğinde gerçekçi sırlar değil, `ci_test_...` veya `analyzepanel_...` gibi açıkça test olduğu belli olan kalıplar kullanılmalıdır.

---

## 5. Geliştirici Günlük İş Akışı

1. **Dal Açma:**
   ```bash
   git checkout main
   git pull origin main
   git checkout -b feat/yeni-ozellik
   ```
2. **Yerel Doğrulama:**
   ```bash
   # Backend derleme ve testleri
   cd backend
   ./mvnw clean test
   
   # Frontend lint ve testleri
   cd ../frontend
   npm run lint
   npm test
   ```
3. **Push ve PR:**
   ```bash
   git add .
   git commit -m "feat(modul): yapilan degisiklik ozeti"
   git push origin feat/yeni-ozellik
   ```
4. **Kalite Kapısı Takibi:**
   - GitHub PR arayüzünde 5 kontrolün de yeşil olduğunu doğrulayın.
   - İnceleme onayı alındıktan sonra **Squash and Merge** ile `main` dalına dahil edin.
