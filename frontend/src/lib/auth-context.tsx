import { createContext, useContext, useState, useEffect } from "react";
import type { ReactNode } from "react";
import axios from "axios";
import type { OtpVerifyResponse, RegisterPayload, User } from "./types";
import { authApi } from "./api";
import { toast } from "sonner";

/**
 * AuthContextType: Kimlik doğrulama bağlamında sunulan tüm fonksiyon ve verilerin tipi.
 */
interface AuthContextType {
  user: User | null;         // Giriş yapmış kullanıcının bilgileri
  isAuthenticated: boolean;  // Oturumun açık olup olmadığı
  isLoading: boolean;        // İlk yükleme aşamasında mı?
  requestOtp: (phone: string) => Promise<void>;
  verifyOtp: (phone: string, code: string) => Promise<OtpVerifyResponse>;
  register: (payload: RegisterPayload) => Promise<OtpVerifyResponse>;
  logout: () => Promise<void>;
  setUser: (user: User | null) => void;
}

const AuthContext = createContext<AuthContextType | null>(null);

/**
 * AuthProvider: Uygulama genelinde kimlik doğrulama durumunu (state) yöneten sarmalayıcı bileşen.
 * 
 * <p>K5 Kararı (IST-06 §1.1): Kişisel veriler (ad, e-posta) localStorage'a asla yazılmaz.
 * Oturum açılışta sunucudan /auth/me ile sorgulanır.</p>
 */
export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<User | null>(null);
  const [isLoading, setIsLoading] = useState(true);

  // Sayfa ilk yüklendiğinde oturum durumunu sunucudan sorgula (K5)
  useEffect(() => {
    let isMounted = true;

    authApi.me()
      .then((response) => {
        if (isMounted && response.data?.success && response.data?.data) {
          setUser(response.data.data);
        }
      })
      .catch(() => {
        if (isMounted) {
          setUser(null);
        }
      })
      .finally(() => {
        if (isMounted) {
          setIsLoading(false);
        }
      });

    return () => {
      isMounted = false;
    };
  }, []);

  /**
   * requestOtp: Telefon numarasına tek kullanımlık SMS OTP kodu gönderir.
   */
  const requestOtp = async (phone: string): Promise<void> => {
    try {
      const response = await authApi.requestOtp(phone);
      toast.success(response.data.message || "Doğrulama kodu gönderildi.");
    } catch (error: unknown) {
      let message = "Kod gönderilemedi.";
      if (axios.isAxiosError(error)) {
        message = error.response?.data?.message || message;
      }
      toast.error(message);
      throw error;
    }
  };

  /**
   * verifyOtp: Girilen OTP kodunu doğrular.
   * Kayıtlı ise oturum açar ve kullanıcıyı günceller.
   */
  const verifyOtp = async (phone: string, code: string): Promise<OtpVerifyResponse> => {
    try {
      const response = await authApi.verifyOtp(phone, code);
      const verifyData = response.data.data;

      if (verifyData.registered && verifyData.user) {
        setUser(verifyData.user);
        toast.success(response.data.message || "Giriş başarılı.");
      }

      return verifyData;
    } catch (error: unknown) {
      let message = "Kod doğrulanamadı.";
      if (axios.isAxiosError(error)) {
        message = error.response?.data?.message || message;
      }
      toast.error(message);
      throw error;
    }
  };

  /**
   * register: Yeni kullanıcı kaydını OTP kanıtı ve profil bilgileriyle tamamlar.
   */
  const register = async (payload: RegisterPayload): Promise<OtpVerifyResponse> => {
    try {
      const response = await authApi.register(payload);
      const verifyData = response.data.data;

      if (verifyData.registered && verifyData.user) {
        setUser(verifyData.user);
        toast.success(response.data.message || "Kayıt başarılı.");
      }

      return verifyData;
    } catch (error: unknown) {
      let message = "Kayıt başarısız.";
      if (axios.isAxiosError(error)) {
        message = error.response?.data?.message || message;
      }
      toast.error(message);
      throw error;
    }
  };

  /**
   * logout: Backend çerezlerini temizler ve yerel state'i sıfırlar.
   */
  const logout = async (): Promise<void> => {
    try {
      await authApi.logout();
    } catch (error) {
      console.error("Logout hatası:", error);
    } finally {
      setUser(null);
      toast.info("Oturum kapatıldı.");
    }
  };

  return (
    <AuthContext.Provider value={{ 
      user, 
      isAuthenticated: !!user, 
      isLoading, 
      requestOtp, 
      verifyOtp, 
      register, 
      logout,
      setUser 
    }}>
      {children}
    </AuthContext.Provider>
  );
}

/**
 * useAuth: Context verilerine kolay erişim sağlayan özel hook.
 */
export const useAuth = () => {
  const context = useContext(AuthContext);
  if (!context) throw new Error("useAuth must be used within AuthProvider");
  return context;
};
