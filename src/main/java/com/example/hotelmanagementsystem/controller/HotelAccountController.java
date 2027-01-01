package com.example.hotelmanagementsystem.controller;

import com.example.hotelmanagementsystem.service.HotelAccountService;
import com.example.hotelmanagementsystem.service.HotelAccountService.Account;
import com.example.hotelmanagementsystem.service.HotelAccountService.Edit;
import com.example.hotelmanagementsystem.service.HotelAccountService.Invite;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;

@RestController
@RequestMapping("/api/staff/hotels/{hotelId}/accounts")
@RequiredArgsConstructor
public class HotelAccountController {
    private final HotelAccountService accounts;

    @GetMapping
    public List<Account> list(Principal manager, @PathVariable long hotelId) {
        return accounts.list(manager.getName(), hotelId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public void invite(Principal manager, @PathVariable long hotelId, @RequestBody @Valid Invite request) {
        accounts.invite(manager.getName(), hotelId, request);
    }

    @PutMapping("/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void edit(Principal manager, @PathVariable long hotelId, @PathVariable long userId,
                     @RequestBody @Valid Edit request) {
        accounts.edit(manager.getName(), hotelId, userId, request);
    }
}
