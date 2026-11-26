package com.youtubeclone.service;

import com.youtubeclone.config.AppProperties;
import com.youtubeclone.domain.auth.RefreshTokenEntity;
import com.youtubeclone.domain.channel.ChannelEntity;
import com.youtubeclone.domain.user.RoleEntity;
import com.youtubeclone.domain.user.UserEntity;
import com.youtubeclone.repository.ChannelRepository;
import com.youtubeclone.repository.RefreshTokenRepository;
import com.youtubeclone.repository.RoleRepository;
import com.youtubeclone.repository.UserRepository;
import com.youtubeclone.security.JwtService;
import com.youtubeclone.web.dto.AuthResponse;
import com.youtubeclone.web.dto.LoginRequest;
import com.youtubeclone.web.dto.RegisterRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class AuthService {

    private static final String ROLE_USER = "USER";

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final ChannelRepository channelRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final SlugService slugService;
    private final long refreshTtlDays;
    private final SecureRandom secureRandom = new SecureRandom();

    public AuthService(
            UserRepository userRepository,
            RoleRepository roleRepository,
            ChannelRepository channelRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            SlugService slugService,
            AppProperties properties
    ) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.channelRepository = channelRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.slugService = slugService;
        this.refreshTtlDays = properties.jwt().refreshTtlDays();
    }

    @Transactional
    public AuthResult register(RegisterRequest request) {
        String email = request.email().trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new ServiceException(HttpStatus.CONFLICT, "Пользователь с таким email уже существует");
        }
        RoleEntity userRole = roleRepository.findByName(ROLE_USER)
                .orElseThrow(() -> new IllegalStateException("Role USER not seeded"));

        UserEntity user = new UserEntity();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setDisplayName(request.displayName() != null ? request.displayName().trim() : email.split("@")[0]);
        user.setRoles(Set.of(userRole));
        userRepository.save(user);

        ChannelEntity channel = new ChannelEntity();
        channel.setUserId(user.getId());
        channel.setTitle(user.getDisplayName() + " Channel");
        String base = user.getDisplayName() != null ? user.getDisplayName() : email;
        channel.setSlug(slugService.uniqueChannelSlug(base, channelRepository::existsBySlug));
        channelRepository.save(channel);

        return issueTokens(user);
    }

    @Transactional(readOnly = true)
    public AuthResult login(LoginRequest request) {
        String email = request.email().trim().toLowerCase();
        UserEntity user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ServiceException(HttpStatus.UNAUTHORIZED, "Неверный email или пароль"));
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new ServiceException(HttpStatus.UNAUTHORIZED, "Неверный email или пароль");
        }
        if (!"ACTIVE".equals(user.getStatus())) {
            throw new ServiceException(HttpStatus.FORBIDDEN, "Учётная запись недоступна");
        }
        return issueTokens(user);
    }

    @Transactional
    public AuthResult refresh(String rawRefreshToken) {
        String hash = hashToken(rawRefreshToken);
        RefreshTokenEntity stored = refreshTokenRepository.findByTokenHashAndRevokedAtIsNull(hash)
                .orElseThrow(() -> new ServiceException(HttpStatus.UNAUTHORIZED, "Недействительный refresh-токен"));
        if (stored.getExpiresAt().isBefore(Instant.now())) {
            throw new ServiceException(HttpStatus.UNAUTHORIZED, "Refresh-токен истёк");
        }
        UserEntity user = userRepository.findById(stored.getUserId())
                .orElseThrow(() -> new ServiceException(HttpStatus.UNAUTHORIZED, "Пользователь не найден"));
        stored.setRevokedAt(Instant.now());
        return issueTokens(user);
    }

    @Transactional
    public void logout(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }
        refreshTokenRepository.findByTokenHashAndRevokedAtIsNull(hashToken(rawRefreshToken))
                .ifPresent(token -> {
                    token.setRevokedAt(Instant.now());
                    refreshTokenRepository.save(token);
                });
    }

    private AuthResult issueTokens(UserEntity user) {
        List<String> roles = user.getRoles().stream().map(RoleEntity::getName).toList();
        String accessToken = jwtService.createAccessToken(user.getId(), user.getEmail(), roles);
        String refreshToken = createRefreshToken();
        saveRefreshToken(user.getId(), refreshToken);
        AuthResponse body = new AuthResponse(
                accessToken,
                user.getId(),
                user.getEmail(),
                user.getDisplayName(),
                roles
        );
        return new AuthResult(body, refreshToken);
    }

    private void saveRefreshToken(UUID userId, String rawToken) {
        RefreshTokenEntity entity = new RefreshTokenEntity();
        entity.setUserId(userId);
        entity.setTokenHash(hashToken(rawToken));
        entity.setExpiresAt(Instant.now().plusSeconds(refreshTtlDays * 24 * 3600));
        refreshTokenRepository.save(entity);
    }

    private String createRefreshToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private String hashToken(String raw) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    public record AuthResult(AuthResponse response, String refreshToken) {
    }
}