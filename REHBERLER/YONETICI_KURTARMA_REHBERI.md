# 🚨 YÖNETİCİ KİLİTLENME VE KURTARMA İŞLETİM REHBERİ (T-075 / S-027)

Bu rehber, sistem yöneticisinin şifresini unutması, hesabın kilitlenmesi veya erişim kaybedilmesi durumunda izlenecek sunucu seviyesi acil kurtarma ve ikinci yönetici oluşturma prosedürlerini içerir (T-077 Runbook'u için kaynak dokümandır).

---

## 0. 🏁 İLK KURULUM SONRASI YÖNETİCİ ŞİFRESİ ERİŞİMİ (T-074 / T-076)

Temiz veritabanı kurulumunda `DataInitializer`, `INITIAL_ADMIN_EMAIL` ile belirtilen ilk yönetici hesabını otomatik oluşturur. Ancak güvenlik zırhı (`ENG-10 §1`) gereği **oluşturulan rastgele şifre konsola veya Docker loglarına ASLA yazılmaz**.

Bu nedenle, temiz bir sunucu/konteyner kurulumunun hemen ardından ilk yönetici şifresini almak için aşağıdaki iki yöntemden biri izlenmelidir:

1. **Önerilen — Doğrudan İlk Yöneticiyi Bilinçli Açma (`--create-admin`):**
   ```bash
   docker exec analyzepanel-backend java -jar app.jar --create-admin=yonetici@kurum.com --name="Kurum Müdürü"
   ```
2. **Otomatik Açılan İlk Yöneticinin Şifresini Sıfırlama (`--recover-admin`):**
   ```bash
   docker exec analyzepanel-backend java -jar app.jar --recover-admin=admin@admin.com
   ```

Bu komutlar tek seferlik geçici şifreyi çağıran operatörün TTY terminaline basar ve ilk girişte `mustChangePassword=true` ile şifre değişimini zorunlu kılar.

---

## 1. ⚠️ İKİNCİ YÖNETİCİ HESABI ÖNERİSİ

Sistemde tek bir yönetici hesabının bulunması ciddi bir operasyonel risktir (Single Point of Failure). Yönetici şifresini unuttuğunda, tarayıcı çerezlerini kaybettiğinde veya hesap kilitlendiğinde web arayüzü üzerinden kurtarma (SMTP "şifremi unuttum" akışı güvenlik ve ürün kararı gereği bilinçli olarak bulunmadığından — S-011, S-013) mümkün değildir.

> **ÖNEMLİ TAVSİYE:**
> Sistem kurulumu yapıldıktan hemen sonra en az bir adet **ikinci yönetici hesabı** (yedek müdür/yönetici) tanımlanmalıdır.
> Yönetici panelinin "Genel Bakış" sekmesinde sistemde tek yönetici kaldığında belirgin bir güvenlik tavsiye kartı görüntülenir.

---

## 2. 🔐 SUNUCUDAN YÖNETİCİ ŞİFRE KURTARMA (CLI)

Kurtarma mekanizmasının güvenliği için **kesinlikle hiçbir HTTP / REST API ucu açılmamıştır** (`IST-01 §3.2`). Kurtarma işlemi yalnızca üretim sunucusuna SSH/konsol erişimi olan yetkili sistem işletmeni tarafından doğrudan komut satırından tetiklenebilir.

### 2.1. Kurtarma Komutu (Docker Ortamı)

> ⚠️ **HAYATİ GÜVENLİK UYARISI — YALNIZCA `docker exec` KULLANILMALIDIR:**
> Kurtarma ve yeni yönetici oluşturma komutları **mutlaka çalışan mevcut konteyner içinde `docker exec` ile** yürütülmelidir:
> ```bash
> docker exec analyzepanel-backend java -jar app.jar --recover-admin=admin@admin.com
> ```
> ❌ **KESİNLİKLE `docker compose run` veya `docker run` KULLANMAYINIZ!**
> `docker compose run` veya `docker run` kullanıldığında Docker yeni bir konteyner başlatır ve uygulamanın standart konsol çıktısını (stdout) Docker daemon konteyner log dosyalarına (`/var/lib/docker/containers/.../*.log`) kalıcı olarak kaydeder. Bu durum tek seferlik geçici şifrenin diskteki sunucu günlüklerine sızmasına neden olur (`ENG-10 §1` ihlali). `docker exec` ise çalışan process'in çıktısını doğrudan çağıran yöneticinin TTY oturumuna iletir; Docker motoru bunu kalıcı günlük dosyalarına yazmaz.

Canlı ortamda konteyner içerisinden aşağıdaki komut çalıştırılır:

```bash
docker exec analyzepanel-backend java -jar app.jar --recover-admin=admin@admin.com
```

*(Yerel geliştirme ortamında ise:)*
```powershell
cd backend
.\mvnw.cmd spring-boot:run -Dspring-boot.run.arguments="--recover-admin=admin@admin.com"
```

### 2.2. Komutun Gerçekleştirdiği Güvenlik Adımları

1. **Kullanıcı ve Rol Doğrulaması:** Belirtilen e-posta adresinin sistemde var olduğu ve rolünün `MANAGER` olduğu teyit edilir. Yönetici olmayan kullanıcıların veya kayıtlı olmayan e-postaların şifresi sıfırlanmaz (`ENG-11 §3.3`).
2. **Güvenli Geçici Şifre Üretimi:** `PasswordGenerator` kullanılarak 12 karakterlik, karışmayan harf ve rakamlardan oluşan (`CSPRNG`) güçlü bir geçici şifre üretilir.
3. **Parola Hashleme (ENG-11 §1.1):** Şifre BCrypt cost 12 ile hash'lenerek veritabanına kaydedilir.
4. **İlk Girişte Zorunlu Değişim (ENG-11 §1.2):** Kullanıcının `must_change_password` bayrağı `true` yapılır; yönetici bu geçici şifreyle giriş yaptığında şifre değiştirmeden sisteme erişemez.
5. **Oturum ve Token İptali (ENG-11 §2.4):** Yöneticinin `credentials_invalidated_at` damgası güncellenir ve mevcut tüm Refresh Token kayıtları silinir. Çalınmış veya açık kalmış tüm eski oturumlar anında düşürülür.
6. **Denetim Günlüğü (ENG-10 §1):** `audit_logs` tablosuna `action = "ADMIN_RECOVERY"`, `ipAddress = "127.0.0.1 (CLI)"` kaydı düşülür.
7. **Sır İzolasyonu (ENG-10 §1):** Üretilen geçici şifre **asla log dosyalarına, konsol logger'ına veya Sentry'ye yazılmaz**. Yalnızca komutu çalıştıran yöneticinin terminaline tek seferlik basılır.

### 2.3. Örnek Terminal Çıktısı

```text
================================================================================
✅ [ANALYZEPANEL] YÖNETİCİ ŞİFRE KURTARMA İŞLEMİ BAŞARIYLA TAMAMLANDI
================================================================================
Yönetici E-Posta: admin@admin.com
Yeni Geçici Şifre: dnhwYkD9t8zd

ÖNEMLİ GÜVENLİK NOTLARI (ENG-10 §1 / ENG-11 §1.2):
1. Bu şifre sistem loglarına KESİNLİKLE kaydedilmemiştir ve bir daha gösterilmeyecektir.
2. Yönetici sisteme giriş yaptığında şifresini zorunlu olarak değiştirecektir.
3. Önceki tüm açık oturumlar ve belirteçler güvenlik gereği iptal edilmiştir.
4. İşlem denetim günlüğüne (audit_logs) işlenmiştir.
================================================================================
```

---

## 3. 👥 İKİNCİ YÖNETİCİ HESABI OLUŞTURMA (CLI)

Sistemde ikinci bir yönetici tanımlamak için yine sunucu terminalinden aşağıdaki komut yürütülür:

```bash
docker exec analyzepanel-backend java -jar app.jar --create-admin=ikinci.yonetici@kurum.com --name="Ahmet Yılmaz"
```

Bu komut:
- `ikinci.yonetici@kurum.com` e-postasıyla `MANAGER` rolünde aktif bir kullanıcı açar.
- 12 karakterlik ilk giriş şifresi üretir ve terminale tek seferlik basar.
- `must_change_password = true` bayrağını etkinleştirir.
- `audit_logs` tablosuna `ADMIN_CREATE` kaydı atar.

---

## 4. 📋 İLK GİRİŞ VE DOĞRULAMA KONTROL LİSTESİ

1. Terminalde verilen tek seferlik şifre ile web arayüzünden (`/giris`) oturum açılır.
2. Karşılanan şifre değiştirme ekranında yeni ve güçlü bir şifre belirlenir.
3. Yönetici paneline girildiğinde sistemde artık 2 yönetici olduğu için "Genel Bakış" sekmesindeki sarı uyarı kartının otomatik olarak kaybolduğu gözlemlenir.
4. İstenirse veritabanında denetim kaydı kontrol edilebilir:
   ```sql
   SELECT id, action, user_email, ip_address, details, timestamp 
   FROM audit_logs 
   WHERE action IN ('ADMIN_RECOVERY', 'ADMIN_CREATE') 
   ORDER BY timestamp DESC LIMIT 5;
   ```
