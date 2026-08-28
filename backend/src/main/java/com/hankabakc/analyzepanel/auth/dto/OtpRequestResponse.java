package com.hankabakc.analyzepanel.auth.dto;

/**
 * OtpRequestResponse: Kod gönderme isteği başarılı olduğunda dönen yanıt gövdesidir (T-017).
 *
 * <p>Mühendislik Standartları:</p>
 * <ul>
 *   <li>APP-01 §2.1: Bir sonraki kod isteğinin ne zaman kabul edileceği bir iş kuralıdır ve
 *       sunucuda hesaplanır. İstemci bu süreyi tahmin etmez, yalnızca gösterir.</li>
 *   <li>ENG-11 §1.2: Değer yalnızca telefon numarasına ait kod geçmişinden hesaplanır; numaranın
 *       kayıtlı olup olmamasına göre değişmez, dolayısıyla kullanıcı sayımına yol açmaz.</li>
 * </ul>
 *
 * @param nextAllowedInSeconds Bir sonraki kod isteğinin kabul edileceği ana kadar geçmesi gereken saniye
 */
public record OtpRequestResponse(
        int nextAllowedInSeconds
) {
}
