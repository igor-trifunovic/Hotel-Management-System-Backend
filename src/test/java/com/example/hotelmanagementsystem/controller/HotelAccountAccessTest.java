package com.example.hotelmanagementsystem.controller;

import com.example.hotelmanagementsystem.enums.Role;
import com.example.hotelmanagementsystem.model.Hotel;
import com.example.hotelmanagementsystem.model.User;
import com.example.hotelmanagementsystem.repository.HotelRepository;
import com.example.hotelmanagementsystem.repository.UserRepository;
import com.example.hotelmanagementsystem.service.JWTService;
import com.example.hotelmanagementsystem.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@AutoConfigureMockMvc
class HotelAccountAccessTest extends AbstractIntegrationTest {
    @org.springframework.test.context.bean.override.mockito.MockitoBean
    org.springframework.mail.javamail.JavaMailSender mail;

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;
    @Autowired UserRepository users;
    @Autowired HotelRepository hotels;
    @Autowired JWTService tokens;

    @Test
    void managersCanOnlyChangeOtherAccountsInsideTheirEntireScope() throws Exception {
        long a = hotel();
        long b = hotel();
        User manager = account(Role.MANAGER, a);
        User colleague = account(Role.MANAGER, a, b);
        User receptionist = account(Role.RECEPTIONIST, a);
        User guest = account(Role.USER, a);
        String path = "/api/staff/hotels/" + a;
        String auth = bearer(manager);
        String oldToken = bearer(receptionist);

        mvc.perform(get("/api/staff/me").header("Authorization", bearer(guest)))
                .andExpect(status().isForbidden());
        mvc.perform(get(path + "/accounts").header("Authorization", oldToken))
                .andExpect(status().isForbidden());
        mvc.perform(get(path + "/overview").header("Authorization", oldToken))
                .andExpect(status().isForbidden());
        mvc.perform(get(path + "/overview").header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rooms").value(0));
        mvc.perform(get("/api/staff/hotels/" + b + "/accounts").header("Authorization", auth))
                .andExpect(status().isForbidden());
        mvc.perform(get(path + "/accounts").header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].password").doesNotExist());

        change(auth, a, manager, Role.USER, true, 403);
        change(auth, a, colleague, Role.RECEPTIONIST, false, 403);
        change(auth, a, colleague, Role.MANAGER, true, 403);
        change(auth, a, receptionist, Role.MANAGER, false, 204);
        mvc.perform(get(path + "/accounts").header("Authorization", oldToken))
                .andExpect(status().isOk());
        change(auth, a, receptionist, Role.RECEPTIONIST, false, 204);
        mvc.perform(get(path + "/accounts").header("Authorization", oldToken))
                .andExpect(status().isForbidden());
        change(auth, a, receptionist, Role.RECEPTIONIST, true, 204);
        mvc.perform(get("/api/staff/me").header("Authorization", oldToken))
                .andExpect(status().isUnauthorized());
        assertThat(users.findById(receptionist.getId()).orElseThrow().isDisabled()).isTrue();
    }

    @Test
    void createsScopedAccountsAndProtectsGuestHistoryAcrossHotels() throws Exception {
        long a = hotel();
        long b = hotel();
        User manager = account(Role.MANAGER, a);
        User desk = account(Role.RECEPTIONIST, a);
        String url = "/api/staff/hotels/" + a + "/accounts";
        String email = UUID.randomUUID() + "@example.com";
        String invite = """
                {"name":"Desk","email":"%s","role":"RECEPTIONIST"}
                """.formatted(email);
        mvc.perform(post(url).header("Authorization", bearer(desk))
                .contentType(MediaType.APPLICATION_JSON).content(invite)).andExpect(status().isForbidden());
        mvc.perform(post(url).header("Authorization", bearer(manager))
                .contentType(MediaType.APPLICATION_JSON).content(invite)).andExpect(status().isCreated());
        User added = users.findByEmail(email).orElseThrow();
        assertThat(users.isStaffAtHotel(email, a)).isTrue();
        assertThat(users.isStaffAtHotel(email, b)).isFalse();
        change(bearer(manager), a, added, Role.USER, false, 204);
        assertThat(users.isStaffAtHotel(email, a)).isFalse();
        jdbc.sql("INSERT INTO hotel_guest(user_id, hotel_id) VALUES (?, ?)").params(added.getId(), b).update();
        change(bearer(manager), a, added, Role.USER, true, 403);
        assertThat(users.findById(added.getId()).orElseThrow().isDisabled()).isFalse();
    }

    private void change(String token, long hotelId, User target, Role role, boolean disabled, int expected)
            throws Exception {
        mvc.perform(put("/api/staff/hotels/{hotelId}/accounts/{id}", hotelId, target.getId())
                .header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"Changed","role":"%s","disabled":%s}
                        """.formatted(role, disabled))).andExpect(status().is(expected));
    }

    private String bearer(User user) {
        return "Bearer " + tokens.generateToken(user);
    }

    private long hotel() {
        Hotel h = new Hotel();
        h.setName(UUID.randomUUID().toString());
        h.setLocation("Berlin");
        return hotels.save(h).getId();
    }

    private User account(Role role, long... ids) {
        User user = users.save(User.builder().name(role.name()).email(UUID.randomUUID() + "@example.com")
                .password("unused").role(role).build());
        for (long id : ids) {
            jdbc.sql("INSERT INTO hotel_staff (user_id, hotel_id) VALUES (?, ?)")
                    .params(user.getId(), id).update();
        }
        return user;
    }
}
