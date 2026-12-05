package com.martin.risk.api;

import com.martin.risk.service.ProfileService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/profile")
public class ProfileController {

    private final ProfileService service;

    public ProfileController(ProfileService service) {
        this.service = service;
    }

    @PutMapping
    public ProfileView update(
            @RequestHeader(value = "X-API-Key", required = false) String apiKey,
            @Valid @RequestBody ProfileRequest request) {
        return service.update(apiKey, request);
    }
}
