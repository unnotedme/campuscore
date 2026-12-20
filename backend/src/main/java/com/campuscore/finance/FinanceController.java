package com.campuscore.finance;

import com.campuscore.finance.FinanceService.*;
import com.campuscore.student.StudentAccess;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class FinanceController {
    private final FinanceService service;
    private final StudentAccess access;

    public FinanceController(FinanceService service, StudentAccess access) {
        this.service = service;
        this.access = access;
    }

    @GetMapping("/account/me") public Account mine() { return service.account(access.me()); }
    @GetMapping("/students/{id}/account") public Account account(@PathVariable long id) { return service.account(id); }
    @PostMapping("/students/{id}/account") public Account record(@PathVariable long id, @RequestBody NewEntry r) { return service.record(id, r); }

    @GetMapping("/admin/finance/balances") @PreAuthorize("hasRole('ADMIN')") public List<Balance> balances() { return service.balances(); }
    @GetMapping("/admin/finance/rates") @PreAuthorize("hasRole('ADMIN')") public List<Rate> rates() { return service.rates(); }
    @PostMapping("/admin/finance/rates") @PreAuthorize("hasRole('ADMIN')") public List<Rate> saveRate(@RequestBody NewRate r) { return service.saveRate(r); }
    @PostMapping("/admin/finance/assess/{termId}") @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Integer> assess(@PathVariable long termId) { return Map.of("students", service.assessTerm(termId)); }
    @PostMapping("/admin/finance/sync-holds") @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Integer> syncHolds() { return Map.of("changed", service.syncAllFinancialHolds()); }
}
