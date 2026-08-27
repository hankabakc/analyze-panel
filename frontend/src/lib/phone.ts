/**
 * phone.ts: Telefon numarası temizleme ve okunur (3-3-2-2) biçimlendirme saf fonksiyonları.
 * React veya herhangi bir UI çerçevesine bağımlılığı yoktur.
 * 
 * Kurallar (T-003):
 * K1 — Numara 10 hanedir, 5XX XXX XX XX biçiminde gösterilir.
 * K2 — Ekranda boşluklu, sunucuya/state'e boşluksuz gider.
 * K3 — Baştaki 0 sessizce atılır (0532... -> 532...), yönetici 0000000000 numarası korunur.
 */

/**
 * cleanPhone: Rakam dışındaki tüm karakterleri temizler, baştaki '0'ı düşürür ve en fazla 10 hane döndürür.
 * @param value Kullanıcının girdiği ham metin
 * @returns 10 haneli saf rakam dizisi
 */
export function cleanPhone(value: string): string {
  if (!value) return "";
  let digits = value.replace(/\D/g, "");

  // Baştaki 0'ı sessizce düşür (05XX... -> 5XX...), ancak yönetici 000... numarasını koru
  if (digits.startsWith("0") && digits.length > 1 && digits[1] !== "0") {
    digits = digits.slice(1);
  }

  return digits.slice(0, 10);
}

/**
 * formatPhone: 10 haneli telefon numarasını 3-3-2-2 (5XX XXX XX XX) okunur biçimine dönüştürür.
 * Eksik girişlerde de akıcı formatlama sağlar (ör. 5321 -> 532 1).
 * @param value Temiz veya yarı temiz telefon numarası
 * @returns Biçimlendirilmiş telefon numarası
 */
export function formatPhone(value: string): string {
  const digits = cleanPhone(value);
  if (!digits) return "";

  const parts: string[] = [];
  if (digits.length > 0) parts.push(digits.slice(0, 3));
  if (digits.length > 3) parts.push(digits.slice(3, 6));
  if (digits.length > 6) parts.push(digits.slice(6, 8));
  if (digits.length > 8) parts.push(digits.slice(8, 10));

  return parts.join(" ");
}
