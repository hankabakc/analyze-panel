import { useState, useEffect } from "react";
import axios from "axios";
import { useAuth } from "@/lib/auth-context";
import { cleanPhone, formatPhone } from "@/lib/phone";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Card, CardContent } from "@/components/ui/card";
import { 
  Smartphone, ShieldCheck, ArrowRight, 
  ArrowLeft, RotateCcw, Loader2, Building2, 
  Mail, KeyRound, Eye, EyeOff 
} from "lucide-react";

/**
 * AuthController: T-011 gereğince iki kanallı ("E-posta ile Giriş" ve "Telefon ile Giriş")
 * kimlik doğrulama arayüz bileşenidir.
 * 
 * <p>Mühendislik Standartları ve Kararlar:</p>
 * <ul>
 *   <li>T-011 / K1: E-posta+şifre ve telefon+SMS OTP olmak üzere iki sekme sunulur.</li>
 *   <li>T-007 / K6: Her iki kanalda da "Beni Hatırla (30 gün)" seçeneği desteklenir.</li>
 *   <li>T-005 / K1: Kayıtlılık bilgisi sızdırılmaz (ENG-11 §1.2).</li>
 *   <li>T-005 / K2: Kayıtsız numara kapalı kapı kuruma yönlendirme kartını görür.</li>
 *   <li>T-003: Telefon numarası 10 haneye sınırlıdır, ekranda 3-3-2-2 (5XX XXX XX XX) biçiminde görünür.</li>
 * </ul>
 */
export function AuthController() {
  const { login, requestOtp, verifyOtp } = useAuth();
  
  // Giriş Kanalı: 'PHONE' (Telefon + SMS OTP, Varsayılan) | 'EMAIL' (E-posta + Şifre) (B-26 / T-011 K1)
  const [authChannel, setAuthChannel] = useState<"EMAIL" | "PHONE">("PHONE");

  // E-Posta ile Giriş Form State'leri (T-011 / K1)
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [showPassword, setShowPassword] = useState(false);
  const [emailRememberMe, setEmailRememberMe] = useState(false);

  // Telefon ile Giriş Adım Yönetimi: 'phone' -> 'code' -> 'unregistered'
  const [step, setStep] = useState<"phone" | "code" | "unregistered">("phone");
  const [phoneNumber, setPhoneNumber] = useState("");
  const [code, setCode] = useState("");
  const [phoneRememberMe, setPhoneRememberMe] = useState(false);
  
  // UI Durumları
  const [isLoading, setIsLoading] = useState(false);
  const [cooldown, setCooldown] = useState(0);

  // 60 saniyelik SMS yeniden gönderme geri sayımı (ENG-11 / Cooldown Koruma)
  useEffect(() => {
    if (cooldown <= 0) return;
    const timer = setInterval(() => {
      setCooldown((prev) => prev - 1);
    }, 1000);
    return () => clearInterval(timer);
  }, [cooldown]);

  /**
   * E-posta + Şifre ile Oturum Açma (T-009 / T-011)
   */
  const handleEmailLogin = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!email.trim() || !password) return;

    setIsLoading(true);
    try {
      await login(email.trim(), password, emailRememberMe);
      // Başarılı girişte auth-context state'i günceller ve App.tsx yönlendirir
    } catch {
      // Hata mesajı auth-context tarafından toast ile gösterilir
    } finally {
      setIsLoading(false);
    }
  };

  /**
   * 1. Adım: Telefon numarasına OTP kodu talep etme
   */
  const handleRequestOtp = async (e: React.FormEvent) => {
    e.preventDefault();
    const rawPhone = cleanPhone(phoneNumber);
    if (rawPhone.length !== 10) return;

    setIsLoading(true);
    try {
      const nextAllowedInSeconds = await requestOtp(rawPhone);
      setStep("code");
      setCooldown(nextAllowedInSeconds); // T-017: süreyi sunucu bildirir, istemci tahmin etmez
    } catch (err: unknown) {
      // T-014C / B-38 & B-40: Hız sınırı (429) durumunda adım DEĞİŞTİRİLMEZ (telefon adımında kalınır),
      // sayaç doğrudan sunucunun Retry-After başlığından beslenir.
      if (axios.isAxiosError(err) && err.response?.status === 429) {
        const retryHeader = err.response.headers["retry-after"];
        const retrySec = retryHeader ? parseInt(retryHeader, 10) : 60;
        if (!isNaN(retrySec) && retrySec > 0) {
          setCooldown(retrySec);
        }
      }
    } finally {
      setIsLoading(false);
    }
  };

  /**
   * Tekrar OTP Kodu İsteme (Cooldown kontrolüyle)
   */
  const handleResendOtp = async () => {
    if (cooldown > 0 || isLoading) return;
    const rawPhone = cleanPhone(phoneNumber);

    setIsLoading(true);
    try {
      const nextAllowedInSeconds = await requestOtp(rawPhone);
      setCooldown(nextAllowedInSeconds); // T-017: süreyi sunucu bildirir
      setCode("");
    } catch (err: unknown) {
      // T-014C / B-40: Hız sınırı (429) durumunda Retry-After başlığından gelen süreyi sayaca bağla
      if (axios.isAxiosError(err) && err.response?.status === 429) {
        const retryHeader = err.response.headers["retry-after"];
        const retrySec = retryHeader ? parseInt(retryHeader, 10) : 60;
        if (!isNaN(retrySec) && retrySec > 0) {
          setCooldown(retrySec);
        }
      }
    } finally {
      setIsLoading(false);
    }
  };

  /**
   * 2. Adım: OTP Kodunu Doğrulama
   */
  const handleVerifyOtp = async (e: React.FormEvent) => {
    e.preventDefault();
    const rawPhone = cleanPhone(phoneNumber);
    if (code.length < 6) return;

    setIsLoading(true);
    try {
      const response = await verifyOtp(rawPhone, code, phoneRememberMe);
      if (!response.registered) {
        // T-005 / K2: Kayıtsız kullanıcı profil formu görmez, kuruma yönlendirme kartını görür
        setStep("unregistered");
      }
    } catch {
      // Hatalı kod durumunda ekran açık kalır, kullanıcı tekrar deneyebilir
    } finally {
      setIsLoading(false);
    }
  };

  /**
   * KANAL 1: E-posta ve Şifre ile Giriş Kartı (T-011)
   */
  const renderEmailLoginTab = () => (
    <form onSubmit={handleEmailLogin} className="space-y-5">
      {/* E-posta Adresi */}
      <div className="space-y-1.5 text-left">
        <label className="text-[10px] font-black text-slate-400 uppercase tracking-widest ml-4">
          E-Posta Adresi
        </label>
        <div className="relative">
          <Mail className="absolute left-5 top-1/2 -translate-y-1/2 h-5 w-5 text-slate-300" />
          <Input 
            type="email"
            autoComplete="username"
            placeholder="ad.soyad@analyzepanel.local" 
            value={email} 
            onChange={(e) => setEmail(e.target.value)} 
            disabled={isLoading}
            className="h-16 pl-14 rounded-2xl border-2 border-slate-50 bg-slate-50 focus:bg-white focus:border-slate-900 font-bold transition-all text-sm"
          />
        </div>
      </div>

      {/* Şifre */}
      <div className="space-y-1.5 text-left">
        <label className="text-[10px] font-black text-slate-400 uppercase tracking-widest ml-4">
          Şifre
        </label>
        <div className="relative">
          <KeyRound className="absolute left-5 top-1/2 -translate-y-1/2 h-5 w-5 text-slate-300" />
          <Input 
            type={showPassword ? "text" : "password"}
            autoComplete="current-password"
            placeholder="••••••••••••" 
            value={password} 
            onChange={(e) => setPassword(e.target.value)} 
            disabled={isLoading}
            className="h-16 pl-14 pr-12 rounded-2xl border-2 border-slate-50 bg-slate-50 focus:bg-white focus:border-slate-900 font-bold transition-all text-base"
          />
          <button
            type="button"
            onClick={() => setShowPassword(!showPassword)}
            className="absolute right-2 top-1/2 -translate-y-1/2 h-11 w-11 flex items-center justify-center text-slate-400 hover:text-slate-700 transition-colors"
            tabIndex={-1}
          >
            {showPassword ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
          </button>
        </div>
      </div>

      {/* Beni Hatırla (30 gün) */}
      {/* T-032: Onay kutusu 16x16; etkileşim alanı satırın tamamıdır (IST-02 §3.1).
          Kapsayıcı <label> olduğu için satırın herhangi bir yerine tıklamak kutuyu değiştirir;
          kutunun görsel boyutu büyütülmedi. */}
      <label htmlFor="emailRememberMe" className="flex items-start space-x-3 text-left p-3.5 rounded-2xl bg-slate-50 border border-slate-100/80 cursor-pointer">
        <input
          id="emailRememberMe"
          type="checkbox"
          checked={emailRememberMe}
          onChange={(e) => setEmailRememberMe(e.target.checked)}
          disabled={isLoading}
          className="mt-0.5 h-4 w-4 rounded border-slate-300 text-slate-900 focus:ring-slate-900 cursor-pointer"
        />
        <span className="text-xs text-slate-600 select-none">
          <span className="font-bold text-slate-800">Beni hatırla (30 gün)</span>
          <p className="text-[10px] text-slate-400 mt-0.5 leading-tight">
            Ortak kullanılan veya halka açık cihazlarda işaretlemeyiniz.
          </p>
        </span>
      </label>

      <Button 
        type="submit" 
        disabled={isLoading || !email.trim() || !password}
        className="w-full h-16 rounded-2xl font-black text-sm uppercase tracking-widest bg-slate-900 hover:bg-slate-800 text-white transition-all shadow-lg active:scale-98"
      >
        {isLoading ? (
          <Loader2 className="h-5 w-5 animate-spin" />
        ) : (
          <>
            Giriş Yap <ArrowRight className="ml-2 h-5 w-5" />
          </>
        )}
      </Button>
    </form>
  );

  /**
   * KANAL 2 - ADIM 1: Telefon Numarası Giriş Kartı
   */
  const renderPhoneStep = () => (
    <form onSubmit={handleRequestOtp} className="space-y-6">
      <div className="space-y-2 text-left">
        <label className="text-[10px] font-black text-slate-400 uppercase tracking-widest ml-4 select-none">
          Telefon Numarası
        </label>
        <div className="relative">
          <Smartphone className="absolute left-5 top-1/2 -translate-y-1/2 h-5 w-5 text-slate-300" />
          <Input 
            type="tel"
            inputMode="tel"
            autoComplete="tel"
            maxLength={13}
            placeholder="5xx xxx xx xx" 
            value={formatPhone(phoneNumber)} 
            onChange={(e) => setPhoneNumber(cleanPhone(e.target.value))} 
            disabled={isLoading}
            className="h-16 pl-14 rounded-2xl border-2 border-slate-50 bg-slate-50 focus:bg-white focus:border-slate-900 font-bold transition-all text-base tracking-wider"
          />
        </div>
      </div>

      {/* T-017 / B-51: Hız sınırına takıldığında kalan süre bu adımda da görünür ve buton kilitlenir. */}
      <Button
        type="submit"
        disabled={isLoading || cooldown > 0 || cleanPhone(phoneNumber).length !== 10}
        className="w-full h-16 rounded-2xl font-black text-sm uppercase tracking-widest bg-slate-900 hover:bg-slate-800 text-white transition-all shadow-lg active:scale-98"
      >
        {isLoading ? (
          <Loader2 className="h-5 w-5 animate-spin" />
        ) : cooldown > 0 ? (
          <>Yeni Kod İçin {cooldown} Saniye</>
        ) : (
          <>
            Doğrulama Kodu Gönder <ArrowRight className="ml-2 h-5 w-5" />
          </>
        )}
      </Button>
    </form>
  );

  /**
   * KANAL 2 - ADIM 2: 6 Haneli OTP Kod Doğrulama Kartı
   */
  const renderCodeStep = () => (
    <div className="w-full max-w-[440px] animate-in zoom-in-95 duration-500 select-none">
      <Card className="rounded-[3rem] border-0 shadow-2xl bg-white overflow-hidden cursor-default">
        <div className="h-2 bg-blue-600"></div>
        <CardContent className="p-10 sm:p-12 text-center">
          <div className="w-20 h-20 bg-blue-50 rounded-[2rem] flex items-center justify-center mx-auto mb-5 border border-blue-100">
            <ShieldCheck className="h-9 w-9 text-blue-600" />
          </div>
          <h2 className="text-3xl font-black text-slate-900 tracking-tighter">Kodu Doğrula</h2>
          <p className="text-[11px] font-bold text-slate-400 uppercase tracking-wider mt-2 mb-8">
            <span className="text-slate-700 font-black">{formatPhone(phoneNumber)}</span> numarasına gönderilen 6 haneli kodu girin
          </p>

          <form onSubmit={handleVerifyOtp} className="space-y-6">
            <div className="space-y-2">
              <Input 
                type="text"
                inputMode="numeric"
                autoComplete="one-time-code"
                maxLength={6}
                placeholder="000000" 
                value={code} 
                onChange={(e) => setCode(e.target.value.replace(/\D/g, "").slice(0, 6))} 
                disabled={isLoading}
                autoFocus
                className="h-20 rounded-[2rem] border-2 border-slate-50 bg-slate-50 focus:bg-white focus:border-blue-600 text-center text-4xl font-black tracking-[0.4em] transition-all"
              />
            </div>

            {/* T-007 / K6: Beni Hatırla (30 gün) Onay Kutusu */}
            {/* T-032: Onay kutusu 16x16; etkileşim alanı satırın tamamıdır (IST-02 §3.1).
                Kapsayıcı <label> olduğu için satırın herhangi bir yerine tıklamak kutuyu değiştirir;
                kutunun görsel boyutu büyütülmedi. */}
            <label htmlFor="phoneRememberMe" className="flex items-start space-x-3 text-left p-3.5 rounded-2xl bg-slate-50 border border-slate-100/80 cursor-pointer">
              <input
                id="phoneRememberMe"
                type="checkbox"
                checked={phoneRememberMe}
                onChange={(e) => setPhoneRememberMe(e.target.checked)}
                disabled={isLoading}
                className="mt-0.5 h-4 w-4 rounded border-slate-300 text-blue-600 focus:ring-blue-500 cursor-pointer"
              />
              <span className="text-xs text-slate-600 select-none">
                <span className="font-bold text-slate-800">Beni hatırla (30 gün)</span>
                <p className="text-[10px] text-slate-400 mt-0.5 leading-tight">
                  Ortak kullanılan veya halka açık cihazlarda işaretlemeyiniz.
                </p>
              </span>
            </label>

            <Button 
              type="submit" 
              disabled={isLoading || code.length < 6}
              className="w-full h-16 rounded-2xl font-black text-sm uppercase tracking-widest bg-blue-600 hover:bg-blue-700 text-white transition-all shadow-lg active:scale-98"
            >
              {isLoading ? (
                <Loader2 className="h-5 w-5 animate-spin" />
              ) : (
                <>
                  Kodu Doğrula <ArrowRight className="ml-2 h-5 w-5" />
                </>
              )}
            </Button>

            <div className="flex items-center justify-between pt-2">
              <button 
                type="button" 
                onClick={() => { setStep("phone"); setCode(""); setPhoneRememberMe(false); }}
                disabled={isLoading}
                className="flex items-center text-[10px] font-black text-slate-400 uppercase tracking-widest hover:text-slate-800 transition-colors py-2"
              >
                <ArrowLeft className="mr-1 h-3.5 w-3.5" /> Numarayı Değiştir
              </button>

              <button 
                type="button" 
                onClick={handleResendOtp}
                disabled={cooldown > 0 || isLoading}
                className={`flex items-center text-[10px] font-black uppercase tracking-widest transition-colors py-2 ${
                  cooldown > 0 ? "text-slate-300 cursor-not-allowed" : "text-blue-600 hover:text-blue-800"
                }`}
              >
                <RotateCcw className="mr-1 h-3.5 w-3.5" />
                {cooldown > 0 ? `Tekrar Gönder (${cooldown}s)` : "Tekrar Kod Gönder"}
              </button>
            </div>
          </form>
        </CardContent>
      </Card>
    </div>
  );

  /**
   * KANAL 2 - ADIM 3: Kayıtsız Kullanıcı İçin Kapalı Kapı Bildirimi (T-005 / K2)
   */
  const renderUnregisteredStep = () => (
    <div className="w-full max-w-[460px] animate-in fade-in slide-in-from-bottom-6 duration-500 select-none">
      <Card className="rounded-[3rem] border-0 shadow-2xl bg-white overflow-hidden cursor-default">
        <div className="h-2 bg-amber-500"></div>
        <CardContent className="p-10 sm:p-12 text-center">
          <div className="w-20 h-20 bg-amber-50 rounded-[2rem] flex items-center justify-center mx-auto mb-5 border border-amber-100">
            <Building2 className="h-9 w-9 text-amber-600" />
          </div>
          <h2 className="text-2xl font-black text-slate-900 tracking-tighter">Hesap Bulunamadı</h2>
          <div className="bg-amber-50/60 border border-amber-200/60 rounded-2xl p-4 my-6 text-left">
            <p className="text-xs text-amber-900 leading-relaxed font-semibold">
              <span className="font-black text-slate-800">{formatPhone(phoneNumber)}</span> numarasına kayıtlı bir hesap bulunmuyor.
            </p>
            <p className="text-[11px] text-amber-700/90 leading-relaxed mt-2">
              Kullanıcı hesapları yalnızca kurum yöneticiniz tarafından oluşturulmaktadır. Lütfen hesabınızın açılması için kurumunuzla iletişime geçin.
            </p>
          </div>

          <Button 
            type="button" 
            onClick={() => { setStep("phone"); setPhoneNumber(""); setCode(""); }}
            className="w-full h-16 rounded-2xl font-black text-sm uppercase tracking-widest bg-slate-900 hover:bg-slate-800 text-white transition-all shadow-lg active:scale-98"
          >
            <ArrowLeft className="mr-2 h-5 w-5" /> Farklı Numara ile Giriş Yap
          </Button>
        </CardContent>
      </Card>
    </div>
  );

  // Telefon akışında kod veya kayıt dışı adımındaysak doğrudan o kartı göster
  if (authChannel === "PHONE" && step === "code") {
    return <div className="w-full flex justify-center">{renderCodeStep()}</div>;
  }

  if (authChannel === "PHONE" && step === "unregistered") {
    return <div className="w-full flex justify-center">{renderUnregisteredStep()}</div>;
  }

  // Ana Giriş Kartı (E-posta veya Telefon sekmeli)
  return (
    <div className="w-full flex justify-center">
      <div className="w-full max-w-[440px] animate-in fade-in slide-in-from-bottom-6 duration-500 select-none">
        <Card className="rounded-[3rem] border-0 shadow-[0_40px_80px_-15px_rgba(0,0,0,0.12)] overflow-hidden bg-white cursor-default">
          <div className="h-2 bg-slate-900"></div>
          <CardContent className="p-8 sm:p-12 text-center">
            {/* Logo / İkon */}
            <div className="w-20 h-20 bg-slate-50 rounded-[2rem] flex items-center justify-center mx-auto mb-5 border border-slate-100/50 shadow-inner">
              {authChannel === "EMAIL" ? (
                <KeyRound className="h-9 w-9 text-slate-800" />
              ) : (
                <Smartphone className="h-9 w-9 text-slate-800" />
              )}
            </div>

            <h2 className="text-3xl font-black text-slate-900 tracking-tighter">Giriş Yap</h2>
            <p className="text-[11px] font-bold text-slate-400 uppercase tracking-widest mt-2 mb-6">
              Kurum hesabınıza erişim yönteminizi seçin
            </p>

            {/* İki Kanallı Sekme Seçici (T-011 / K1) */}
            <div className="grid grid-cols-2 gap-1.5 p-1.5 rounded-2xl bg-slate-100/80 mb-6">
              <button
                type="button"
                onClick={() => setAuthChannel("EMAIL")}
                disabled={isLoading}
                className={`tap-44 py-2.5 px-3 rounded-xl font-black text-xs transition-all flex items-center justify-center gap-1.5 ${
                  authChannel === "EMAIL"
                    ? "bg-white text-slate-900 shadow-sm"
                    : "text-slate-500 hover:text-slate-900"
                }`}
              >
                <Mail className="h-3.5 w-3.5" /> E-Posta
              </button>
              <button
                type="button"
                onClick={() => setAuthChannel("PHONE")}
                disabled={isLoading}
                className={`tap-44 py-2.5 px-3 rounded-xl font-black text-xs transition-all flex items-center justify-center gap-1.5 ${
                  authChannel === "PHONE"
                    ? "bg-white text-slate-900 shadow-sm"
                    : "text-slate-500 hover:text-slate-900"
                }`}
              >
                <Smartphone className="h-3.5 w-3.5" /> SMS OTP
              </button>
            </div>

            {/* Seçili Sekme Formu */}
            {authChannel === "EMAIL" ? renderEmailLoginTab() : renderPhoneStep()}
          </CardContent>
        </Card>
      </div>
    </div>
  );
}
