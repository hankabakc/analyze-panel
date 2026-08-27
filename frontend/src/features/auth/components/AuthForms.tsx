import { useState, useEffect } from "react";
import { useAuth } from "@/lib/auth-context";
import { cleanPhone, formatPhone } from "@/lib/phone";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Card, CardContent } from "@/components/ui/card";
import { 
  Smartphone, ShieldCheck, ArrowRight, 
  ArrowLeft, RotateCcw, Loader2, Building2 
} from "lucide-react";

/**
 * AuthController: T-002, T-003 ve T-005 gereğince tek akışlı kapalı sistem
 * (Telefon -> OTP -> Varsa Giriş / Yoksa Kuruma Yönlendirme) kimlik doğrulama arayüz bileşenidir.
 * 
 * <p>Tasarım İlkeleri:</p>
 * <ul>
 *   <li>T-005 / K1: Numara kayıtlılık bilgisi ilk adımda sızdırılmaz (ENG-11 §1.2).</li>
 *   <li>T-005 / K2: Kayıtsız numara profil formu görmez; kuruma başvuru mesajı görür.</li>
 *   <li>T-005: Açık kayıt (register) akışı ve profil tamamlama adımı tamamen kaldırılmıştır.</li>
 *   <li>T-003: Telefon numarası 10 haneye sınırlıdır, ekranda 3-3-2-2 (5XX XXX XX XX) biçiminde görünür.</li>
 * </ul>
 */
export function AuthController() {
  const { requestOtp, verifyOtp } = useAuth();
  
  // Adım yönetimi: 'phone' (1. Adım) -> 'code' (2. Adım) -> 'unregistered' (Kayıtsız kapalı kapı bildirimi)
  const [step, setStep] = useState<"phone" | "code" | "unregistered">("phone");
  
  // Form durumları (phoneNumber her zaman 10 haneli saf rakam tutar)
  const [phoneNumber, setPhoneNumber] = useState("");
  const [code, setCode] = useState("");
  const [rememberMe, setRememberMe] = useState(false);
  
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
      const response = await verifyOtp(rawPhone, code, rememberMe);
      if (!response.registered) {
        // T-005 / K2: Kayıtsız kullanıcı profil formu görmez, kuruma yönlendirme kartını görür
        setStep("unregistered");
      }
      // registered: true ise context oturumu otomatik açar ve dashboard yüklenir
    } catch {
      // Hatalı kod durumunda ekran açık kalır, kullanıcı tekrar deneyebilir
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
            <h2 className="text-3xl font-black text-slate-900 tracking-tighter">Giriş Yap</h2>
            <p className="text-[11px] font-bold text-slate-400 uppercase tracking-widest mt-2">
              Kurum hesabınıza erişmek için telefon numaranızı girin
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

            {/* T-007 / K6: Beni Hatırla (30 gün) Onay Kutusu (Varsayılan işaretsiz) */}
            <div className="flex items-start space-x-3 text-left p-3.5 rounded-2xl bg-slate-50 border border-slate-100/80">
              <input
                id="rememberMe"
                type="checkbox"
                checked={rememberMe}
                onChange={(e) => setRememberMe(e.target.checked)}
                disabled={isLoading}
                className="mt-0.5 h-4 w-4 rounded border-slate-300 text-blue-600 focus:ring-blue-500 cursor-pointer"
              />
              <label htmlFor="rememberMe" className="text-xs text-slate-600 cursor-pointer select-none">
                <span className="font-bold text-slate-800">Beni hatırla (30 gün)</span>
                <p className="text-[10px] text-slate-400 mt-0.5 leading-tight">
                  Ortak kullanılan veya halka açık cihazlarda işaretlemeyiniz.
                </p>
              </label>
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
                onClick={() => { setStep("phone"); setCode(""); setRememberMe(false); }}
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
   * ADIM 3: Kayıtsız Kullanıcı İçin Kapalı Kapı Bildirimi (T-005 / K2)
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

  return (
    <div className="w-full flex justify-center">
      {step === "phone" && renderPhoneStep()}
      {step === "code" && renderCodeStep()}
      {step === "unregistered" && renderUnregisteredStep()}
    </div>
  );
}
