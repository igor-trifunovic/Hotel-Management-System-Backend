package com.example.hotelmanagementsystem.service;

import com.example.hotelmanagementsystem.repository.UserRepository;
import com.example.hotelmanagementsystem.enums.Role;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class HotelStaffAccess {

    private final UserRepository users;
    private final JdbcClient jdbc;

    public record Session(Role role, List<Long> hotelIds) {}

    public Session session(String email) {
        List<Long> ids = jdbc.sql("""
                SELECT s.hotel_id FROM hotel_staff s JOIN users u ON u.id = s.user_id
                WHERE u.email = ? AND NOT u.disabled AND u.role IN ('MANAGER', 'RECEPTIONIST')
                ORDER BY s.hotel_id
                """).param(email).query(Long.class).list();
        if (ids.isEmpty()) throw new SecurityException("No hotel assignment.");
        return new Session(users.findByEmail(email).orElseThrow().getRole(), ids);
    }

    public void requireManager(String email, Long hotelId) {
        requireMembership(email, hotelId);
        if (users.findByEmail(email).orElseThrow().getRole() != Role.MANAGER) {
            throw new SecurityException("Hotel management access required.");
        }
    }

    public void requireMembership(String email, Long hotelId) {
        if (!users.isStaffAtHotel(email, hotelId)) {
            throw new SecurityException("Staff access to this hotel is forbidden.");
        }
    }
}
