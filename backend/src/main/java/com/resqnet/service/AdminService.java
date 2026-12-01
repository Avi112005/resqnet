package com.resqnet.service;

import com.resqnet.domain.AppUser;
import com.resqnet.domain.Repositories.DistrictRepository;
import com.resqnet.domain.Repositories.SeverityRepository;
import com.resqnet.domain.Repositories.UserRepository;
import com.resqnet.domain.SeverityLevel;
import com.resqnet.web.ApiException;
import com.resqnet.web.Dtos.CreateUserRequest;
import com.resqnet.web.Dtos.UpdateUserRequest;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** User accounts and system settings, managed by administrators. */
@Service
public class AdminService {
    private final UserRepository users;
    private final DistrictRepository districts;
    private final SeverityRepository severities;
    private final PasswordEncoder encoder;

    public AdminService(UserRepository users, DistrictRepository districts, SeverityRepository severities, PasswordEncoder encoder) {
        this.users = users;
        this.districts = districts;
        this.severities = severities;
        this.encoder = encoder;
    }

    @Transactional(readOnly = true)
    public List<AppUser> users() {
        return users.findAllByOrderByRoleAscUsernameAsc();
    }

    @Transactional
    public AppUser createUser(CreateUserRequest req) {
        checkPasswordLength(req.password());
        if (users.findByUsername(req.username()).isPresent())
            throw new ApiException(HttpStatus.CONFLICT, "The username \"" + req.username() + "\" is already taken.");
        String district = districts.findByName(req.district().trim())
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "Unknown district: " + req.district())).name;
        AppUser u = new AppUser(req.username(), encoder.encode(req.password()), AppUser.Role.valueOf(req.role()), district);
        u.mustChangePassword = true; // the person chooses their own password at first sign-in
        return users.save(u);
    }

    /** Enables/disables an account or sets a new password. An administrator cannot lock themselves out. */
    @Transactional
    public AppUser updateUser(long id, UpdateUserRequest req, String me) {
        AppUser u = users.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "User not found."));
        if (req.active() != null && !req.active() && u.active) {
            if (u.username.equals(me)) throw new ApiException(HttpStatus.CONFLICT, "You cannot disable your own account.");
            if (u.role == AppUser.Role.ADMIN && users.countByRoleAndActiveTrue(AppUser.Role.ADMIN) <= 1)
                throw new ApiException(HttpStatus.CONFLICT, "At least one administrator must stay active.");
        }
        if (req.active() != null && req.active() != u.active) {
            u.active = req.active();
            if (!u.active) u.tokenVersion++; // signed-out everywhere
        }
        if (req.password() != null && !req.password().isBlank()) {
            checkPasswordLength(req.password());
            u.passwordHash = encoder.encode(req.password());
            u.mustChangePassword = true; // a reset password is temporary
            u.tokenVersion++;            // old sign-ins stop working
        }
        return u;
    }

    /** A signed-in user changes their own password (needs the current one). */
    @Transactional
    public AppUser changeOwnPassword(String username, String current, String next) {
        AppUser u = users.findByUsername(username).orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Please sign in again."));
        checkPasswordLength(next);
        if (!encoder.matches(current, u.passwordHash)) throw new ApiException(HttpStatus.BAD_REQUEST, "The current password is wrong.");
        if (encoder.matches(next, u.passwordHash)) throw new ApiException(HttpStatus.BAD_REQUEST, "The new password must be different from the current one.");
        u.passwordHash = encoder.encode(next);
        u.mustChangePassword = false;
        u.tokenVersion++; // every other sign-in of this user stops working; the caller gets a new token
        return u;
    }

    /** BCrypt uses at most 72 bytes; longer passwords are refused instead of failing with a server error. */
    public static void checkPasswordLength(String password) {
        if (password != null && password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72)
            throw new ApiException(HttpStatus.BAD_REQUEST, "The password is too long (at most 72 bytes).");
    }

    @Transactional(readOnly = true)
    public List<SeverityLevel> severities() {
        return severities.findAllByOrderByRankAsc();
    }

    /** Changes a severity multiplier. Incidents already reported keep the multiplier they were assessed with. */
    @Transactional
    public SeverityLevel updateSeverity(String name, double multiplier) {
        SeverityLevel s = severities.findByName(name)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Unknown severity: " + name));
        s.multiplier = multiplier;
        return s;
    }
}
