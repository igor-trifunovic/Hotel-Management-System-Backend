package com.example.hotelmanagementsystem.controller;

import com.example.hotelmanagementsystem.service.HotelStaffAccess;
import com.example.hotelmanagementsystem.service.HotelOverviewService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/staff")
public class StaffOverviewController {
    private final HotelStaffAccess access;
    private final HotelOverviewService overview;

    @GetMapping("/me")
    public HotelStaffAccess.Session me(Principal staff) {
        return access.session(staff.getName());
    }

    @GetMapping("/hotels/{hotelId}/overview")
    public HotelOverviewService.Overview overview(Principal manager, @PathVariable long hotelId) {
        return overview.forHotel(manager.getName(), hotelId);
    }
}
