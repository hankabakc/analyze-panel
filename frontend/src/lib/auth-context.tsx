import { createContext, useContext, useState, useEffect } from "react";
import type { ReactNode } from "react";
import { useNavigate } from "react-router-dom";
import axios from "axios";
import type { OtpVerifyResponse, User } from "./types";
import { authApi } from "./api";
import { toast } from "sonner";

/**
 * AuthContextType: Kimlik doğrulama bağlamında sunulan tüm fonksiyon ve verilerin tipi.
 * T-005: Açık kayıt kalktığı için register metodu çıkarılmıştır.
 */
interface AuthContextType {
  user: User | null;         // Giriş yapmış kullanıcının bilgileri
  isAuthenticated: boolean;  // Oturumun açık olup olmadığı
  isLoading: boolean;        // İlk yükleme aşamasında mı?
  login: (email: string, password: string, rememberMe?: boolean) => Promise<User>;
  changePassword: (newPassword: string, currentPassword?: string) => Promise<User>;
  requestOtp: (phone: string) => Promise<number>;
  verifyOtp: (phone: string, code: string, rememberMe?: boolean) => Promise<OtpVerifyResponse>;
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
  const navigate = useNavigate();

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
   * login: E-posta ve şifre ile sisteme giriş yapar (T-009 / T-011).
   */
  const login = async (email: string, password: string, rememberMe?: boolean): Promise<User> => {
    try {
      const response = await authApi.login({ email, password, rememberMe });
      const loggedInUser = response.data.data;
      setUser(loggedInUser);
      navigate('/');
      toast.success(response.data.message || "Giriş başarılı.");
      return loggedInUser;
    } catch (error: unknown) {
      let message = "Giriş yapılamadı.";
      if (axios.isAxiosError(error)) {
        message = error.response?.data?.message || message;
      }
      toast.error(message);
      throw error;
    }
  };

  /**
   * changePassword: Zorunlu ilk şifre veya şifre güncelleme işlemini gerçekleştirir (T-009 / T-011 / T-015).
   */
  const changePassword = async (newPassword: string, currentPassword?: string): Promise<User> => {
    try {
      const response = await authApi.changePassword({ currentPassword, newPassword });
      const updatedUser = response.data.data;
      setUser(updatedUser);
      toast.success(response.data.message || "Şifreniz başarıyla değiştirildi.");
      return updatedUser;
    } catch (error: unknown) {
      let message = "Şifre değiştirilemedi.";
      if (axios.isAxiosError(error)) {
        message = error.response?.data?.message || message;
      }
      toast.error(message);
      throw error;
    }
  };

  /**
   * requestOtp: Telefon numarasına tek kullanımlık SMS OTP kodu gönderir.
   * T-017: Bir sonraki isteğin kaç saniye sonra kabul edileceğini sunucudan alıp döndürür;
   * istemci bu süreyi tahmin etmez (APP-01 §2.1).
   */
  const requestOtp = async (phone: string): Promise<number> => {
    try {
      const response = await authApi.requestOtp(phone);
      toast.success(response.data.message || "Doğrulama kodu gönderildi.");
      return response.data.data?.nextAllowedInSeconds ?? 60;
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
  const verifyOtp = async (phone: string, code: string, rememberMe?: boolean): Promise<OtpVerifyResponse> => {
    try {
      const response = await authApi.verifyOtp(phone, code, rememberMe);
      const verifyData = response.data.data;

      if (verifyData.registered && verifyData.user) {
        setUser(verifyData.user);
        navigate('/');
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
   * logout: Backend çerezlerini temizler ve yerel state'i sıfırlar.
   * T-060 / IST-01 §3.2: Çıkış yapıldığında her zaman dashboard/ana rota (/) rotasına geçilir.
   */
  const logout = async (): Promise<void> => {
    try {
      await authApi.logout();
    } catch (error) {
      console.error("Logout hatası:", error);
    } finally {
      setUser(null);
      navigate('/');
      toast.info("Oturum kapatıldı.");
    }
  };

  return (
    <AuthContext.Provider value={{ 
      user, 
      isAuthenticated: !!user, 
      isLoading, 
      login,
      changePassword,
      requestOtp, 
      verifyOtp, 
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
