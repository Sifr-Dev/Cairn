package dev.sifr.cairn.api;

import dev.sifr.cairn.api.dto.StatsResponse;
import dev.sifr.cairn.domain.ChainHasher;
import dev.sifr.cairn.service.CairnService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
@Tag(name = "admin", description = "Operator endpoints")
public class AdminController {

    private final CairnService service;

    public AdminController(CairnService service) {
        this.service = service;
    }

    @GetMapping("/stats")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Registry counts", description = "Authorisation matrix check target: ADMIN only.")
    @SecurityRequirement(name = "bearer-jwt")
    public StatsResponse stats() {
        return new StatsResponse(service.count(), service.attestationCount(), service.countByStatus(),
                ChainHasher.CHAIN_VERSION);
    }
}
