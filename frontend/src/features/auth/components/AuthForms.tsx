import { useState, useEffect } from "react";
import { useAuth } from "@/lib/auth-context";
import { cleanPhone, formatPhone } from "@/lib/phone";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Card, CardContent } from "@/components/ui/card";
import { 
  Smartphone, ShieldCheck, UserPlus, ArrowRight, 
  GraduationCap, Briefcase, ArrowLeft, RotateCcw, Loader2 
} from "lucide-react";

/**
 * AuthController: T-002 ve T-003 gereğince tek akışlı (Telefon -> OTP -> Varsa Giriş / Yoksa Profil)
 * kimlik doğrulama arayüz bileşenidir.
 * 
 * <p>Tasarım İlkeleri:</p>
 * <ul>
 *   <li>K1: Sekme ayrımı yoktur; adımlı tek akış ('phone' | 'code' | 'profile') çalışır.</li>
 *   <li>K2: OTP kodu 3. adım (kayıt) gönderilene kadar state'te korunur.</li>
 *   <li>K3: Arayüzde hiçbir şifre alanı yer almaz.</li>
 *   <li>K4: Numara kayıtlılık bilgisi ilk adımda tahmin edilmez/sızdırılmaz (ENG-11 §1.2).</li>
 *   <li>T-003: Telefon numarası 10 haneye sınırlıdır, ekranda 3-3-2-2 (5XX XXX XX XX) biçiminde görünür.</li>
 * </ul>
 */
export function AuthController() {
  const { requestOtp, verifyOtp, register } = useAuth();
  
  // Adım yönetimi: 'phone' (1. Adım) -> 'code' (2. Adım) -> 'profile' (3. Adım - Sadece kayıtsızlar için)
  const [step, setStep] = useState<"phone" | "code" | "profile">("phone");
  
  // Form durumları (phoneNumber her zaman 10 haneli saf rakam tutar)
  const [phoneNumber, setPhoneNumber] = useState("");
  const [code, setCode] = useState("");
  const [fullName, setFullName] = useState("");
  const [email, setEmail] = useState("");
  const [role, setRole] = useState<"STUDENT" | "TEACHER">("STUDENT");
  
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
   * 1. Adım: Telefon numarasına OTP kodu talep etme
   */
  const handleRequestOtp = async (e: React.FormEvent) => {
    e.preventDefault();
    const rawPhone = cleanPhone(phoneNumber);
    if (rawPhone.length !== 10) return;

    setIsLoading(true);
    try {
      await requestOtp(rawPhone);
      setStep("code");
      setCooldown(60); // 60 saniyelik sayacı başlat
    } catch {
      // Hata mesajı auth-context tarafından toast ile gösterilir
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
      await requestOtp(rawPhone);
      setCooldown(60);
      setCode("");
    } catch {
      // Hata toast ile gösterilir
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
      const response = await verifyOtp(rawPhone, code);
      if (!response.registered) {
        // Kayıtsız kullanıcı: Kodu saklayarak profil doldurma adımına geç
        setStep("profile");
      }
      // registered: true ise context oturumu otomatik açar ve dashboard yüklenir
    } catch {
      // Hatalı kod durumunda ekran açık kalır, kullanıcı tekrar deneyebilir
    } finally {
      setIsLoading(false);
    }
  };

  /**
   * 3. Adım: Profil Bilgileriyle Kaydı Tamamlama (Kayıtsız Kullanıcılar)
   */
  const handleRegister = async (e: React.FormEvent) => {
    e.preventDefault();
    const rawPhone = cleanPhone(phoneNumber);
    if (!fullName.trim() || !email.trim()) return;

    setIsLoading(true);
    try {
      await register({
        phoneNumber: rawPhone,
        code, // 2. adımda girilmiş olan kanıt kodu
        fullName: fullName.trim(),
        email: email.trim(),
        role
      });
      // Başarılı kayıt sonrası context oturumu açar
    } catch {
      // Hata toast ile gösterilir
    } finally {
      setIsLoading(false);
    }
  };

  /**
   * ADIM 1: Telefon Numarası Giriş Kartı
   */
  const renderPhoneStep = () => (
    <div className="w-full max-w-[440px] animate-in fade-in slide-in-from-bottom-6 duration-500 select-none">
      <Card className="rounded-[3rem] border-0 shadow-[0_40px_80px_-15px_rgba(0,0,0,0.12)] overflow-hidden bg-white cursor-default">
        <div className="h-2 bg-slate-900"></div>
        <CardContent className="p-10 sm:p-12">
          <div className="flex flex-col items-center text-center mb-8 select-none">
            <div className="w-20 h-20 bg-slate-50 rounded-[2rem] flex items-center justify-center mb-5 border border-slate-100/50 shadow-inner">
              <Smartphone className="h-9 w-9 text-slate-800" />
            </div>
            <h2 className="text-3xl font-black text-slate-900 tracking-tighter">Giriş Yap & Kayıt Ol</h2>
            <p className="text-[11px] font-bold text-slate-400 uppercase tracking-widest mt-2">
              Devam etmek için telefon numaranızı girin
            </p>
          </div>

          <form onSubmit={handleRequestOtp} className="space-y-6">
            <div className="space-y-2">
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

            <Button 
              type="submit" 
              disabled={isLoading || cleanPhone(phoneNumber).length !== 10}
              className="w-full h-16 rounded-2xl font-black text-sm uppercase tracking-widest bg-slate-900 hover:bg-slate-800 text-white transition-all shadow-lg active:scale-98"
            >
              {isLoading ? (
                <Loader2 className="h-5 w-5 animate-spin" />
              ) : (
                <>
                  Doğrulama Kodu Gönder <ArrowRight className="ml-2 h-5 w-5" />
                </>
              )}
            </Button>
          </form>
        </CardContent>
      </Card>
    </div>
  );

  /**
   * ADIM 2: 6 Haneli OTP Kod Doğrulama Kartı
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
                onClick={() => { setStep("phone"); setCode(""); }}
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
   * ADIM 3: Profil Detayları Formu (Yalnızca kayıtsız numaralar için)
   */
  const renderProfileStep = () => (
    <div className="w-full max-w-[560px] animate-in fade-in slide-in-from-right-10 duration-700 select-none">
      <Card className="rounded-[4rem] border-0 shadow-2xl bg-white overflow-hidden cursor-default">
        <div className="h-2 bg-emerald-500"></div>
        <CardContent className="p-10 sm:p-14">
          <div className="text-center mb-8 select-none">
            <div className="w-20 h-20 bg-emerald-50 rounded-[2rem] flex items-center justify-center mx-auto mb-5 border border-emerald-100">
              <UserPlus className="h-9 w-9 text-emerald-600" />
            </div>
            <h2 className="text-3xl font-black text-slate-900 tracking-tighter">Profilinizi Tamamlayın</h2>
            <p className="text-[11px] font-bold text-slate-400 uppercase tracking-widest mt-2">
              İlk kez giriş yapıyorsunuz. Lütfen bilgilerinizi doldurun.
            </p>
          </div>

          <form onSubmit={handleRegister} className="space-y-6">
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <div className="space-y-2">
                <label className="text-[10px] font-black text-slate-400 uppercase tracking-widest ml-4">
                  Ad Soyad
                </label>
                <Input 
                  placeholder="Ad Soyad" 
                  value={fullName}
                  onChange={(e) => setFullName(e.target.value)} 
                  disabled={isLoading}
                  className="h-16 rounded-2xl border-2 border-slate-50 bg-slate-50 focus:bg-white focus:border-emerald-500 font-bold px-6 text-sm"
                />
              </div>

              <div className="space-y-2">
                <label className="text-[10px] font-black text-slate-400 uppercase tracking-widest ml-4">
                  E-Posta Adresi
                </label>
                <Input 
                  type="email"
                  placeholder="ornek@alanadi.com" 
                  value={email}
                  onChange={(e) => setEmail(e.target.value)} 
                  disabled={isLoading}
                  className="h-16 rounded-2xl border-2 border-slate-50 bg-slate-50 focus:bg-white focus:border-emerald-500 font-bold px-6 text-sm"
                />
              </div>
            </div>

            {/* Rol Seçimi (Öğrenci veya Eğitmen - Şifre alanı kesinlikle yok) */}
            <div className="space-y-2 pt-2">
              <label className="text-[10px] font-black text-slate-400 uppercase tracking-widest ml-4">
                Hesap Türü
              </label>
              <div className="grid grid-cols-2 gap-4">
                <button 
                  type="button"
                  onClick={() => setRole("STUDENT")}
                  disabled={isLoading}
                  className={`p-5 rounded-[2rem] border-2 transition-all flex flex-col items-center gap-3 cursor-pointer ${
                    role === "STUDENT" 
                      ? "border-emerald-500 bg-emerald-50/40 shadow-lg text-emerald-900" 
                      : "border-slate-50 bg-slate-50/50 hover:border-slate-200 text-slate-600"
                  }`}
                >
                  <GraduationCap className={`h-8 w-8 ${role === "STUDENT" ? "text-emerald-600" : "text-slate-300"}`} />
                  <span className="text-[10px] font-black uppercase tracking-widest">Öğrenci</span>
                </button>

                <button 
                  type="button"
                  onClick={() => setRole("TEACHER")}
                  disabled={isLoading}
                  className={`p-5 rounded-[2rem] border-2 transition-all flex flex-col items-center gap-3 cursor-pointer ${
                    role === "TEACHER" 
                      ? "border-emerald-500 bg-emerald-50/40 shadow-lg text-emerald-900" 
                      : "border-slate-50 bg-slate-50/50 hover:border-slate-200 text-slate-600"
                  }`}
                >
                  <Briefcase className={`h-8 w-8 ${role === "TEACHER" ? "text-emerald-600" : "text-slate-300"}`} />
                  <span className="text-[10px] font-black uppercase tracking-widest">Eğitmen</span>
                </button>
              </div>
            </div>

            <Button 
              type="submit" 
              disabled={isLoading || !fullName.trim() || !email.trim()}
              className="w-full h-20 rounded-[2.5rem] font-black text-base uppercase tracking-widest bg-slate-900 hover:bg-slate-800 text-white mt-4 shadow-xl shadow-slate-200 active:scale-98 transition-all"
            >
              {isLoading ? (
                <Loader2 className="h-6 w-6 animate-spin" />
              ) : (
                <>
                  Kaydı Tamamla <ArrowRight className="ml-2 h-5 w-5" />
                </>
              )}
            </Button>

            <div className="flex justify-center pt-2">
              <button 
                type="button" 
                onClick={() => setStep("code")}
                disabled={isLoading}
                className="flex items-center text-[10px] font-black text-slate-400 uppercase tracking-widest hover:text-slate-800 transition-colors py-2"
              >
                <ArrowLeft className="mr-1 h-3.5 w-3.5" /> Kod Adımına Geri Dön
              </button>
            </div>
          </form>
        </CardContent>
      </Card>
    </div>
  );

  return (
    <div className="w-full flex justify-center">
      {step === "phone" && renderPhoneStep()}
      {step === "code" && renderCodeStep()}
      {step === "profile" && renderProfileStep()}
    </div>
  );
}
