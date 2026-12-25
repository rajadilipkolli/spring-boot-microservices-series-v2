/*** Licensed under MIT License Copyright (c) 2026 Raja Kolli. ***/
package com.example.paymentservice.repositories;

import com.example.paymentservice.entities.DltRecord;
import com.example.paymentservice.entities.DltRecordStatus;
import java.util.List;
import java.util.Optional;

/** Repository for persisted dead-letter topic records using jOOQ. */
public interface DltRecordRepository {

    DltRecord save(DltRecord record);

    Optional<DltRecord> findById(Long id);

    List<DltRecord> findByStatusOrderByCreatedAtDesc(DltRecordStatus status);

    List<DltRecord> findAllByOrderByCreatedAtDesc();
}
