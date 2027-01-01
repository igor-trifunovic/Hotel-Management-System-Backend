package com.example.hotelmanagementsystem.service;

import com.example.hotelmanagementsystem.enums.Role;
import com.example.hotelmanagementsystem.exception.ConflictException;
import com.example.hotelmanagementsystem.model.User;
import com.example.hotelmanagementsystem.repository.UserRepository;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class HotelAccountService {
    private final HotelStaffAccess access;
    private final UserRepository users;
    private final JdbcClient jdbc;
    private final PasswordEncoder encoder;
    private final PasswordResetService invitations;

    public record Account(long id, String name, String email, Role role, boolean disabled, boolean editable) {}
    public record Invite(@NotBlank @Size(max = 100) String name,
                         @NotBlank @Email @Size(max = 150) String email, @NotNull Role role) {}
    public record Edit(@NotBlank @Size(max = 100) String name, @NotNull Role role, @NotNull Boolean disabled) {}

    // Role and account status are global. Every related hotel must be managed by the caller.
    private static final String DIRECTORY = """
            SELECT u.id, u.name, u.email, u.role, u.disabled,
                (u.id <> actor.id AND NOT EXISTS (
                    SELECT 1 FROM hotel_account_scope scope
                    WHERE scope.user_id = u.id AND NOT EXISTS (
                        SELECT 1 FROM hotel_staff managed
                        WHERE managed.user_id = actor.id AND managed.hotel_id = scope.hotel_id
                    )
                )) AS editable
            FROM users actor
            JOIN hotel_staff s ON s.user_id = actor.id
            JOIN hotel_account_scope a ON a.hotel_id = s.hotel_id
            JOIN users u ON u.id = a.user_id
            WHERE actor.email = ? AND actor.role = 'MANAGER' AND NOT actor.disabled AND s.hotel_id = ?
            """;

    public List<Account> list(String email, long hotelId) {
        access.requireManager(email, hotelId);
        return jdbc.sql(DIRECTORY + " ORDER BY u.name, u.id")
                .params(email, hotelId).query(Account.class).list();
    }

    @Transactional
    public void invite(String email, long hotelId, Invite request) {
        access.requireManager(email, hotelId);
        String address = request.email().trim();
        if (users.existsByEmailIgnoreCase(address)) {
            throw new ConflictException("This email is already in use.");
        }
        User account = users.saveAndFlush(User.builder()
                .name(request.name().trim()).email(address).role(request.role())
                .password(encoder.encode(UUID.randomUUID().toString())).build());
        assign(account.getId(), hotelId, request.role());
        invitations.requestPasswordReset(address);
    }

    private void assign(long userId, long hotelId, Role role) {
        String sql = role == Role.USER
                ? "INSERT INTO hotel_guest(user_id, hotel_id) VALUES (?, ?) ON CONFLICT DO NOTHING"
                : "INSERT INTO hotel_staff(user_id, hotel_id) VALUES (?, ?) ON CONFLICT DO NOTHING";
        jdbc.sql(sql).params(userId, hotelId).update();
    }

    @Transactional
    public void edit(String email, long hotelId, long userId, Edit request) {
        // Serialize competing edits by two managers, then recheck authority on fresh data.
        jdbc.sql("SELECT id FROM users WHERE email = ? OR id = ? ORDER BY id FOR UPDATE")
                .params(email, userId).query(Long.class).list();
        Account target = jdbc.sql(DIRECTORY + " AND u.id = ?")
                .params(email, hotelId, userId).query(Account.class).optional()
                .orElseThrow(() -> new SecurityException("No management access to this account."));
        if (!target.editable()) {
            throw new SecurityException("You cannot edit yourself or accounts outside your hotel scope.");
        }
        if (!target.disabled() && target.role() == Role.MANAGER
                && (request.disabled() || request.role() != Role.MANAGER)) {
            ensureManagerRemains(userId);
        }

        if (target.role() != Role.USER && request.role() == Role.USER) {
            jdbc.sql("""
                    INSERT INTO hotel_guest(user_id, hotel_id)
                    SELECT user_id, hotel_id FROM hotel_staff WHERE user_id = ?
                    ON CONFLICT DO NOTHING
                    """).param(userId).update();
            jdbc.sql("DELETE FROM hotel_staff WHERE user_id = ?").param(userId).update();
        } else if (target.role() == Role.USER && request.role() != Role.USER) {
            // A guest's past stays never grant staff membership at those hotels.
            assign(userId, hotelId, request.role());
        }
        jdbc.sql("UPDATE users SET name = ?, role = ?, disabled = ? WHERE id = ?")
                .params(request.name().trim(), request.role().name(), request.disabled(), userId).update();
    }

    private void ensureManagerRemains(long userId) {
        boolean last = jdbc.sql("""
                SELECT EXISTS (
                    SELECT 1 FROM hotel_staff s WHERE s.user_id = ? AND NOT EXISTS (
                        SELECT 1 FROM hotel_staff other JOIN users m ON m.id = other.user_id
                        WHERE other.hotel_id = s.hotel_id AND m.id <> s.user_id
                          AND m.role = 'MANAGER' AND NOT m.disabled
                    )
                )
                """).param(userId).query(Boolean.class).single();
        if (last) throw new ConflictException("Each hotel needs an active manager.");
    }
}
