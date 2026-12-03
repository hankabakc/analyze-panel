import { useCallback } from "react";
import { useSearchParams } from "react-router-dom";

/**
 * Seçimi adres çubuğunda tutar (?ogrenci=…); detay sayfasından geri dönünce seçim kaybolmaz.
 * replace: her seçim tarayıcı geçmişine ayrı bir adım eklemesin.
 */
export function useUrlParam(key: string) {
  const [params, setParams] = useSearchParams();
  const set = useCallback((value: string | null) => {
    setParams(prev => {
      const next = new URLSearchParams(prev);
      if (value) next.set(key, value); else next.delete(key);
      return next;
    }, { replace: true });
  }, [key, setParams]);
  return [params.get(key), set] as const;
}
