package com.youtubeclone.service;

import com.youtubeclone.domain.user.RoleEntity;
import com.youtubeclone.domain.user.UserEntity;
import com.youtubeclone.repository.RoleRepository;
import com.youtubeclone.repository.UserRepository;
import com.youtubeclone.web.dto.AdminUserResponse;
import com.youtubeclone.web.dto.UpdateUserRolesRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class AdminService {

    private static final Set<String> ALLOWED = Set.of("USER", "MODERATOR", "ADMIN");

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;

    public AdminService(UserRepository userRepository, RoleRepository roleRepository) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
    }

    @Transactional(readOnly = true)
    public AdminUserResponse findByEmail(String email) {
        UserEntity user = userRepository.findByEmailIgnoreCase(email.trim())
                .orElseThrow(() -> new ServiceException(HttpStatus.NOT_FOUND, "Пользователь не найден"));
        return toResponse(user);
    }

    @Transactional
    public AdminUserResponse updateRoles(UUID adminId, UUID targetUserId, UpdateUserRolesRequest request) {
        UserEntity target = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ServiceException(HttpStatus.NOT_FOUND, "Пользователь не найден"));

        List<String> names = request.roles().stream()
                .map(String::trim)
                .map(String::toUpperCase)
                .distinct()
                .toList();
        if (names.isEmpty()) {
            throw new ServiceException(HttpStatus.BAD_REQUEST, "Укажите хотя бы одну роль");
        }
        for (String name : names) {
            if (!ALLOWED.contains(name)) {
                throw new ServiceException(HttpStatus.BAD_REQUEST, "Недопустимая роль: " + name);
            }
        }
        if (adminId.equals(targetUserId) && !names.contains("ADMIN")) {
            throw new ServiceException(HttpStatus.BAD_REQUEST, "Нельзя снять с себя роль ADMIN");
        }

        Set<RoleEntity> roles = new HashSet<>();
        for (String name : names) {
            RoleEntity role = roleRepository.findByName(name)
                    .orElseThrow(() -> new ServiceException(HttpStatus.INTERNAL_SERVER_ERROR, "Роль не найдена: " + name));
            roles.add(role);
        }
        target.setRoles(roles);
        userRepository.save(target);
        return toResponse(target);
    }

    private static AdminUserResponse toResponse(UserEntity user) {
        List<String> roleNames = user.getRoles().stream()
                .map(RoleEntity::getName)
                .sorted()
                .collect(Collectors.toList());
        return new AdminUserResponse(
                user.getId(),
                user.getEmail(),
                user.getDisplayName(),
                roleNames
        );
    }
}