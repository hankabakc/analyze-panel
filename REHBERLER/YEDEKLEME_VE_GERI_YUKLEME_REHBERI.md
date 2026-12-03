# 🛡️ GÜVENLİ YEDEKLEME VE GERİ YÜKLEME İŞLETİM REHBERİ (T-073 / S-027)

Bu doküman, AnalyzePanel sisteminin veri kaybı risklerine (disk arızası, sunucu çökmesi, fidye yazılımı, insan hatası) karşı felaket kurtarma (Disaster Recovery), şifreli yedekleme ve geri yükleme prosedürlerini tanımlar.

---

## 1. 🎯 FELAKET KURTARMA HEDEFLERİ (RPO & RTO)

| Metrik | Hedef | Tanım |
| :--- | :--- | :--- |
| **RPO (Recovery Point Objective)** | **< 24 Saat** | En fazla kabul edilebilir veri kaybı süresi. Her gece 03:00'te alınan otomatik yedeklerle sağlanır. |
| **RTO (Recovery Time Objective)** | **< 15 Dakika** | Sistemin sıfırdan yedekten ayağa kaldırılma süresi. Otomatik geri yükleme betikleriyle sağlanır. |

---

## 2. 🔐 KİŞİSEL VERİ VE ŞİFRELEME ZIRHI (APP-03 §4, ENG-10 §1)

> **NÜKLEER KURAL:** Öğrenci sınav sonuçları, deneme netleri ve karne PDF'leri KVKK kapsamında kişisel veridir (`APP-03 §4`). Açık metin (plaintext) SQL dump veya şifresiz arşiv dosyası diske yazılamaz, harici depolara aktarılamaz.

* Tüm yedek dosyaları **OpenSSL AES-256-CBC (PBKDF2)** ile şifrelenir (`.tar.gz.enc`).
* Şifreleme anahtarı (`BACKUP_ENCRYPTION_KEY`) kod deposunda **kesinlikle tutulmaz**; yalnızca sunucu ortam değişkeni veya güvenli parola yöneticisinde (Bitwarden, Vault) saklanır (`ENG-10 §1`).
* Şifreleme anahtarı olmadan yedek dosyasının açılması veya kurtarılması matematiksel olarak imkansızdır.

---

## 3. 📦 YEDEKLEME İŞLEMİ (BACKUP)

Yedekleme işlemi veritabanının `pg_dump -Fc` (PostgreSQL Custom Binary format) dökümünü, `uploads/` dizinini ve şema/sağlama bilgilerini içeren `metadata.json` dosyasını tek bir şifreli pakette toplar.

### 3.1. Yapılandırma ve Ortam Değişkenleri

Betikler hem komut satırı argümanlarını hem de ortam değişkenlerini destekler:

| Değişken | Varsayılan (Geliştirme) | Canlı Ortam Değeri | Açıklama |
| :--- | :--- | :--- | :--- |
| `BACKUP_ENCRYPTION_KEY` | *(Zorunlu)* | *(Gizli Parola)* | OpenSSL AES-256-CBC anahtarı |
| `BACKUP_DIR` | `./backups` | `/var/backups/analyzepanel` | Şifreli yedeklerin yazılacağı dizin |
| `CONTAINER_NAME` | `analyzepanel-db` | `analyzepanel-db` | PostgreSQL Docker konteyner adı |
| `DB_NAME` | `analyzepanel_db` | `analyzepanel_db` | Yedeklenecek veritabanı adı |
| `DB_USER` | `postgres` | `postgres` | Veritabanı kullanıcısı |
| `UPLOADS_DIR` | `./backend/uploads/analysis` | `/var/lib/analyzepanel/uploads` | Karne PDF'leri ve analiz arşivi dizini |
| `RETENTION_DAYS` | `7` | `7` | Kaç günden eski yedeklerin silineceği |
| `RETENTION_COUNT` | `14` | `14` | Sistemde tutulacak asgari yedek adedi |

> ⚠️ **GÖRÜNÜR UYARI:** Eğer `UPLOADS_DIR` dizini bulunamazsa veya içi boşsa, betik sessizce geçmez; konsola belirgin kırmızı/sarı `[UYARI]` basarak boş arşiv üretildiğini bildirir. Canlı sunucuda dosya deposunun doğru bağlandığından emin olunmalıdır.

### 3.2. Linux / Canlı Sunucu ve Git Bash (Docker Ortamı)

```bash
# Ortam değişkenini belirleyin ve betiği çalıştırın:
export BACKUP_ENCRYPTION_KEY="kuruma-ozel-cok-guclu-yedekleme-parolasi"
# Opsiyonel: export UPLOADS_DIR="/var/lib/analyzepanel/uploads"
./deploy/backup/backup.sh
```

### 3.3. Windows PowerShell (Yerel Geliştirme Ortamı)

```powershell
$env:BACKUP_ENCRYPTION_KEY="kuruma-ozel-cok-guclu-yedekleme-parolasi"
.\deploy\backup\backup.ps1 -UploadsDir "./backend/uploads/analysis"
```

### 3.4. Saklama Politikası (Retention Policy)
* **Süre:** Varsayılan olarak son **7 günün** yedekleri saklanır (`RETENTION_DAYS=7`).
* **Asgari Adet:** Sistemde her zaman en az **14 adet** yedek muhafaza edilir (`RETENTION_COUNT=14`). Bu sayede uzun tatillerde veya seyrek kullanımda eski yedeklerin tamamen silinmesi engellenir.
* Eski yedeklerin temizlenmesi her yedekleme işleminin sonunda otomatik olarak yürütülür.

---

## 4. 🔄 GERİ YÜKLEME İŞLEMİ (RESTORE)

Geri yükleme betiği, şifreli paketi çözer, SHA-256 özetleri üzerinden bütünlük kontrolü yapar ve verileri hedef veritabanına aktarır.

> ⚠️ **CANLI VERİTABANI KORUMA KİLİDİ:**
> Betik varsayılan olarak `analyzepanel_restore_test` isimli hedef veritabanına geri yükleme yapar. Canlı `analyzepanel_db` veritabanının üzerine yanlışlıkla yazılması yazılımsal olarak engellenmiştir. Canlı veritabanına yazmak için `-ForceOverwriteLiveDb` (PowerShell) veya `FORCE_OVERWRITE_LIVE_DB=true` (Bash) açıkça verilmelidir.
>
> 💡 **TEMİZ MAKİNE İLK ÇALIŞTIRMA GARANTİSİ:** Hedef veritabanı sunucuda henüz hiç oluşturulmamış olsa dahi, betik PostgreSQL uyarıları (`NOTICE`) nedeniyle kırılmaz; veritabanı varlığını sessizce denetleyip sıfırdan güvenle oluşturur.

### 4.1. Güvenli Test Geri Yüklemesi (Tatbikat)

```bash
# Linux / Git Bash:
export BACKUP_ENCRYPTION_KEY="kuruma-ozel-cok-guclu-yedekleme-parolasi"
./deploy/backup/restore.sh ./backups/backup_20260912_160000.tar.gz.enc analyzepanel_restore_test

# Windows PowerShell:
$env:BACKUP_ENCRYPTION_KEY="kuruma-ozel-cok-guclu-yedekleme-parolasi"
.\deploy\backup\restore.ps1 -BackupFile .\backups\backup_20260912_160000.tar.gz.enc -TargetDb analyzepanel_restore_test
```

### 4.2. Gerçek Felaket Durumunda Canlı Veritabanına Geri Yükleme

Eğer sunucu tamamen çökmüşse ve canlı veritabanı sıfırdan yeniden oluşturuluyorsa:

```bash
# Linux:
export BACKUP_ENCRYPTION_KEY="kuruma-ozel-cok-guclu-yedekleme-parolasi"
FORCE_OVERWRITE_LIVE_DB=true ./deploy/backup/restore.sh <yedek_dosyasi> analyzepanel_db

# Windows PowerShell:
$env:BACKUP_ENCRYPTION_KEY="kuruma-ozel-cok-guclu-yedekleme-parolasi"
.\deploy\backup\restore.ps1 -BackupFile <yedek_dosyasi> -TargetDb analyzepanel_db -ForceOverwriteLiveDb
```

---

## 5. ⏰ GECELİK OTOMASYON ZAMANLAMASI (⏸ VPS Sonrası)

Sunucu kurulumu (T-072) tamamlandıktan sonra Linux crontab veya systemd timer ile gecelik zamanlama devreye alınır:

```cron
# Her gece 03:00'te şifreli yedek al:
0 3 * * * BACKUP_ENCRYPTION_KEY="parola" /opt/analyzepanel/deploy/backup/backup.sh >> /var/log/analyzepanel_backup.log 2>&1
```

---

## 6. 📋 AYLIK GERİ YÜKLEME TATBİKAT KONTROL LİSTESİ

Sistem yöneticisi her ayın ilk pazartesi günü aşağıdaki adımları yürüterek yedeklerin sağlamlığını test eder:

- [ ] En son alınan `.tar.gz.enc` dosyası indirildi mi?
- [ ] Yanlış parola ile açılmaya çalışıldığında `bad decrypt` hatasıyla durduğu görüldü mü?
- [ ] Doğru parola ile `analyzepanel_restore_test` veritabanına başarıyla yüklendi mi?
- [ ] Flyway şema versiyonu koddaki en son sürümle (`V43`) uyuşuyor mu?
- [ ] Kullanıcı sayısı ve rapor sayısı kaynak veritabanıyla birebir tutarlı mı?
