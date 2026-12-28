package com.maplenou.backend.user;

import com.maplenou.backend.audit.AuditAction;
import com.maplenou.backend.audit.AuditService;
import com.maplenou.backend.common.exception.ApiException;
import com.maplenou.backend.user.dto.ChangePasswordRequest;
import com.maplenou.backend.user.dto.UpdateProfileRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final AuditService auditService;
    private final PasswordEncoder passwordEncoder;

    public User getById(UUID id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Utilisateur introuvable"));
    }

    public User getByPhoneNumber(String phoneNumber) {
        return userRepository.findByPhoneNumber(phoneNumber)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Utilisateur introuvable"));
    }

    @Transactional
    public User updateProfile(UUID id, UpdateProfileRequest request) {
        User user = getById(id);
        if (request.fullName() != null && !request.fullName().isBlank()) {
            user.setFullName(request.fullName());
        }
        if (request.email() != null && !request.email().isBlank()) {
            String email = request.email().trim();
            // Une adresse = un compte : c'est elle qui sert à récupérer le mot de passe.
            if (!email.equalsIgnoreCase(user.getEmail()) && userRepository.existsByEmailIgnoreCase(email)) {
                throw new com.maplenou.backend.common.exception.ApiException(
                        org.springframework.http.HttpStatus.CONFLICT, "Cette adresse email est déjà utilisée par un autre compte");
            }
            user.setEmail(email);
        }
        if (request.avatarUrl() != null) {
            user.setAvatarUrl(request.avatarUrl().isBlank() ? null : request.avatarUrl());
        }
        return userRepository.save(user);
    }

    @Transactional
    public void changePassword(User currentUser, ChangePasswordRequest request) {
        if (!passwordEncoder.matches(request.currentPassword(), currentUser.getPasswordHash())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Mot de passe actuel incorrect");
        }
        currentUser.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        currentUser.setMustChangePassword(false);
        userRepository.save(currentUser);
        auditService.log(currentUser.getId(), AuditAction.PASSWORD_CHANGED,
                "USER", currentUser.getId(), "Mot de passe changé depuis le profil", null);
    }

    // ----- Admin -----

    @Transactional(readOnly = true)
    public Page<User> listUsers(Role role, Boolean active, Pageable pageable) {
        return userRepository.findByFilters(role, active, pageable);
    }

    @Transactional
    public User banUser(UUID targetId, UUID actorId, String ip) {
        User user = getById(targetId);
        if (user.getRole() != null && user.getRole().isStaff()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Impossible de bannir un compte du personnel : utilisez la gestion des comptes du personnel");
        }
        user.setActive(false);
        User saved = userRepository.save(user);
        auditService.log(actorId, AuditAction.USER_BANNED,
                "USER", targetId, "User banned", ip);
        return saved;
    }

    @Transactional
    public User unbanUser(UUID targetId, UUID actorId, String ip) {
        User user = getById(targetId);
        user.setActive(true);
        User saved = userRepository.save(user);
        auditService.log(actorId, AuditAction.USER_UNBANNED,
                "USER", targetId, "User unbanned", ip);
        return saved;
    }

    @Transactional
    public User changeRole(UUID targetId, Role newRole, UUID actorId, String ip) {
        User user = getById(targetId);
        // Les roles du personnel (et leurs comptes) ne se gerent que via /api/admin/staff : MFA
        // obligatoire, mot de passe initial, journal dedie. Jamais par ce changement de role generique.
        if ((newRole != null && newRole.isStaff()) || (user.getRole() != null && user.getRole().isStaff())) {
            throw new ApiException(HttpStatus.FORBIDDEN,
                    "Les roles du personnel se gerent uniquement depuis la gestion des comptes du personnel");
        }
        user.setRole(newRole);
        User saved = userRepository.save(user);
        auditService.log(actorId, AuditAction.USER_ROLE_CHANGED,
                "USER", targetId, "Role → " + newRole, ip);
        return saved;
    }
}
