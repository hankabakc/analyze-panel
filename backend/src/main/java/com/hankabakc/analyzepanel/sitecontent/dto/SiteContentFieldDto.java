package com.hankabakc.analyzepanel.sitecontent.dto;

/**
 * SiteContentFieldDto: Doldurulabilir bir alanın anahtarı ve azami uzunluğu (T-063A).
 * Yönetici editörü sınırları buradan okur.
 */
public record SiteContentFieldDto(String key, int maxLength) {
}
