/*** Licensed under MIT License Copyright (c) 2026 Raja Kolli. ***/
package com.example.paymentservice.web.controllers;

import com.example.paymentservice.entities.DltRecord;
import com.example.paymentservice.entities.DltRecordStatus;
import com.example.paymentservice.services.DltRecordService;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Administrative REST API for inspecting, replaying, and quarantining DLT records. */
@RestController
@RequestMapping("/api/admin/dlt")
public class DltAdminController {

    private final DltRecordService dltRecordService;

    public DltAdminController(DltRecordService dltRecordService) {
        this.dltRecordService = dltRecordService;
    }

    @GetMapping("/records")
    public List<DltRecord> listRecords(
            @RequestParam(name = "status", required = false) @Nullable DltRecordStatus status) {
        return dltRecordService.findRecords(status);
    }

    @GetMapping("/records/{id}")
    public ResponseEntity<DltRecord> getRecord(@PathVariable Long id) {
        return dltRecordService
                .findById(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/records/{id}/replay")
    public ResponseEntity<DltRecord> replayRecord(@PathVariable Long id) {
        return dltRecordService
                .replay(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/records/{id}/quarantine")
    public ResponseEntity<DltRecord> quarantineRecord(@PathVariable Long id) {
        return dltRecordService
                .quarantine(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
