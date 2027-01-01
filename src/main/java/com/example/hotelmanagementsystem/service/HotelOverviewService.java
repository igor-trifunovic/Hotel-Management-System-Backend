package com.example.hotelmanagementsystem.service;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

@Service
@RequiredArgsConstructor
public class HotelOverviewService {
    private final HotelStaffAccess access;
    private final JdbcClient jdbc;

    public record Overview(long rooms, long bookedTonight, long arrivals, long departures,
                           BigDecimal monthlyBookingValue) {}

    public Overview forHotel(String email, long hotelId) {
        access.requireManager(email, hotelId);
        return jdbc.sql("""
                SELECT count(DISTINCT r.id) AS rooms,
                       count(DISTINCT r.id) FILTER (
                           WHERE b.check_in_date <= current_date AND b.check_out_date > current_date
                       ) AS booked_tonight,
                       count(*) FILTER (WHERE b.check_in_date = current_date) AS arrivals,
                       count(*) FILTER (WHERE b.check_out_date = current_date) AS departures,
                       coalesce(sum(b.total_price) FILTER (
                           WHERE b.check_in_date >= date_trunc('month', current_date)
                             AND b.check_in_date < date_trunc('month', current_date) + interval '1 month'
                       ), 0) AS monthly_booking_value
                FROM room r LEFT JOIN reservation b
                    ON b.room_id = r.id AND b.reservation_status <> 'CANCELLED'
                WHERE r.hotel_id = ?
                """).param(hotelId).query(Overview.class).single();
    }
}
