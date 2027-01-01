package com.example.hotelmanagementsystem.repository;

import com.example.hotelmanagementsystem.model.User;
import org.springframework.data.jpa.repository.JpaRepository;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    boolean existsByEmailIgnoreCase(String email);

    Optional<User> findByEmail(String email);

    @Query(value = """
            SELECT EXISTS (
                SELECT 1
                FROM hotel_staff staff
                JOIN users u ON u.id = staff.user_id
                WHERE u.email = :email AND staff.hotel_id = :hotelId
                  AND NOT u.disabled AND u.role IN ('RECEPTIONIST', 'MANAGER')
            )
            """, nativeQuery = true)
    boolean isStaffAtHotel(@Param("email") String email, @Param("hotelId") Long hotelId);

}