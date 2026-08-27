package com.hankabakc.analyzepanel.auth.controller;

import com.hankabakc.analyzepanel.auth.dto.OtpRequestRequest;
import com.hankabakc.analyzepanel.auth.dto.OtpVerifyRequest;
import com.hankabakc.analyzepanel.auth.dto.OtpVerifyResponse;
import com.hankabakc.analyzepanel.auth.dto.RegisterRequest;
import com.hankabakc.analyzepanel.auth.dto.UserDto;
import com.hankabakc.analyzepanel.auth.entity.AppUser;
import com.hankabakc.analyzepanel.auth.entity.RefreshToken;
import com.hankabakc.analyzepanel.auth.service.AuthService;
import com.hankabakc.analyzepanel.auth.service.JwtService;
import com.hankabakc.analyzepanel.auth.service.RefreshTokenService;
import com.hankabakc.analyzepanel.core.audit.annotation.AuditAction;
import com.hankabakc.analyzepanel.core.model.ApiResponse;
import com.hankabakc.analyzepanel.core.security.SecurityUtils;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

/**
 * AuthController: Kimlik doğrulama, OTP tabanlı tek akışlı giriş/kayıt ve
 * oturum yönetimi uç noktalarını sunar.
 */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final RefreshTokenService refreshTokenService;
    private final JwtService jwtService;
    private final SecurityUtils securityUtils;

    public AuthController(AuthService authService,
                          RefreshTokenService refreshTokenService,
                          JwtService jwtService,
                          SecurityUtils securityUtils) {
        this.authService = authService;
        this.refreshTokenService = refreshTokenService;
        this.jwtService = jwtService;
        this.securityUtils = securityUtils;
    }

    /**
     * POST /api/v1/auth/otp/request: Kullanıcının telefonuna tek kullanımlık SMS OTP kodu gönderir.
     */
    @PostMapping("/otp/request")
    @AuditAction("OTP_REQUEST")
    public ApiResponse<Void> requestOtp(@Valid @RequestBody OtpRequestRequest request) {
        authService.sendOtp(request.phoneNumber());
        return ApiResponse.success(null, "Doğrulama kodu gönderildi.");
    }

    /**
     * POST /api/v1/auth/otp/verify: Girilen OTP kodunu doğrular.
     * Kullanıcı kayıtlı ise oturum çerezlerini yazar ve { registered: true, user } döner.
     * Kayıtlı değilse çerez yazmaz ve { registered: false } döner.
     */
    @PostMapping("/otp/verify")
    @AuditAction("LOGIN")
    public ApiResponse<OtpVerifyResponse> verifyOtp(@Valid @RequestBody OtpVerifyRequest request,
                                                    HttpServletResponse response) {
        Map<String, Object> authData = authService.verifyOtp(request.phoneNumber(), request.code());
        boolean registered = (Boolean) authData.get("registered");

        if (registered) {
            String accessToken = (String) authData.get("accessToken");
            String refreshToken = (String) authData.get("refreshToken");
            UserDto user = (UserDto) authData.get("user");

            // Oturum çerezlerini ekle (access: 15 dk, refresh: 7 gün)
            addCookie(response, "access_token", accessToken, 900);
            addCookie(response, "refresh_token", refreshToken, 604800);

            return ApiResponse.success(new OtpVerifyResponse(true, user), "Giriş başarılı.");
        } else {
            // Kayıtsız kullanıcı: çerez basılmaz
            return ApiResponse.success(new OtpVerifyResponse(false, null), "Telefon numarası doğrulandı. Lütfen kaydınızı tamamlayın.");
        }
    }

    /**
     * POST /api/v1/auth/register: Yeni kullanıcıyı OTP kanıtı ve profil bilgileriyle kaydeder.
     */
    @PostMapping("/register")
    @AuditAction("REGISTER")
    public ApiResponse<OtpVerifyResponse> register(@Valid @RequestBody RegisterRequest request,
                                                   HttpServletResponse response) {
        Map<String, Object> authData = authService.register(request);

        String accessToken = (String) authData.get("accessToken");
        String refreshToken = (String) authData.get("refreshToken");
        UserDto user = (UserDto) authData.get("user");

        // Kayıt sonrası otomatik oturum açılır ve çerezler yazılır
        addCookie(response, "access_token", accessToken, 900);
        addCookie(response, "refresh_token", refreshToken, 604800);

        return ApiResponse.success(new OtpVerifyResponse(true, user), "Kayıt başarılı. Onay bekliyor.");
    }

    /**
     * GET /api/v1/auth/me: Oturumdaki kullanıcının profil bilgilerini döner.
     * Oturum yoksa 401 Unauthorized döner (T-002).
     * Denetim logunu kirletmemek için @AuditAction eklenmez.
     */
    @GetMapping("/me")
    public ApiResponse<UserDto> me() {
        AppUser user = securityUtils.getCurrentUser();
        if (user == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Oturum bulunamadı veya süresi doldu.");
        }
        UserDto userDto = new UserDto(user.getId(), user.getEmail(), user.getFullName(), user.getRole(), user.getStatus(), user.getStudentClass());
        return ApiResponse.success(userDto, "Kullanıcı bilgileri alındı.");
    }

    /**
     * POST /api/v1/auth/refresh: Süresi dolan access token'ı geçerli refresh token ile yeniler.
     */
    @PostMapping("/refresh")
    public ApiResponse<Void> refresh(HttpServletRequest request, HttpServletResponse response) {
        String refreshTokenStr = jwtService.extractTokenFromCookie(request, "refresh_token");

        if (refreshTokenStr == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Oturum bulunamadı.");
        }

        RefreshToken refreshToken = refreshTokenService.findByToken(refreshTokenStr)
                .map(refreshTokenService::verifyExpiration)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Oturum süresi doldu."));

        String newAccessToken = jwtService.generateToken(refreshToken.getUser().getEmail());
        addCookie(response, "access_token", newAccessToken, 900); // 15 dk

        return ApiResponse.success(null, "Token yenilendi.");
    }

    /**
     * POST /api/v1/auth/logout: Kullanıcı oturumunu sonlandırır ve tarayıcı çerezlerini temizler.
     */
    @PostMapping("/logout")
    @AuditAction("LOGOUT")
    public ApiResponse<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        String accessToken = jwtService.extractTokenFromCookie(request, "access_token");
        String refreshToken = jwtService.extractTokenFromCookie(request, "refresh_token");

        authService.logout(accessToken, refreshToken);

        // Çerezleri temizle
        addCookie(response, "access_token", null, 0);
        addCookie(response, "refresh_token", null, 0);

        // Tarayıcı hafızasını tamamen imha et (OWASP 2026: Anti-Forensics)
        response.setHeader("Clear-Site-Data", "\"cache\", \"cookies\", \"storage\"");

        return ApiResponse.success(null, "Oturum başarıyla kapatıldı.");
    }

    private void addCookie(HttpServletResponse response, String name, String value, int maxAge) {
        Cookie cookie = new Cookie(name, value);
        cookie.setHttpOnly(true);
        cookie.setSecure(false); // Yerel geliştirme ortamı için false
        cookie.setPath("/");
        cookie.setMaxAge(maxAge);
        response.addCookie(cookie);
    }
}
