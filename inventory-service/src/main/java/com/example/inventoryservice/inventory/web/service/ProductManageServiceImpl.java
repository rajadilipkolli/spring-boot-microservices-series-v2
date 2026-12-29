/***
 <p>
 Licensed under MIT License Copyright (c) 2022-2026 Raja Kolli.
 </p>
 ***/

package com.example.inventoryservice.inventory.web.service;

import com.example.common.dto.ProductDto;
import com.example.common.logging.Loggable;
import com.example.common.multitenancy.TenantContext;
import com.example.inventoryservice.inventory.ProductManageService;
import com.example.inventoryservice.inventory.events.InventoryAvailabilityEvent;
import com.example.inventoryservice.inventory.jooq.tables.records.InventoryRecord;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.util.Assert;

@Service
@Loggable
class ProductManageServiceImpl implements ProductManageService {

    private static final Logger log = LoggerFactory.getLogger(ProductManageServiceImpl.class);

    private final InventoryRepository inventoryRepository;
    private final InventoryJOOQRepository inventoryJOOQRepository;
    private final InventoryMapper inventoryMapper;
    private final InventoryRetryHandler retryHandler;
    private final @Nullable ApplicationEventPublisher eventPublisher;

    /** Creates the product handler with repositories for reads (jOOQ) and writes (JPA). */
    public ProductManageServiceImpl(
            InventoryRepository inventoryRepository,
            InventoryJOOQRepository inventoryJOOQRepository,
            InventoryMapper inventoryMapper,
            InventoryRetryHandler retryHandler) {
        this(inventoryRepository, inventoryJOOQRepository, inventoryMapper, retryHandler, null);
    }

    @Autowired
    public ProductManageServiceImpl(
            InventoryRepository inventoryRepository,
            InventoryJOOQRepository inventoryJOOQRepository,
            InventoryMapper inventoryMapper,
            InventoryRetryHandler retryHandler,
            @Nullable ApplicationEventPublisher eventPublisher) {
        this.inventoryRepository = inventoryRepository;
        this.inventoryJOOQRepository = inventoryJOOQRepository;
        this.inventoryMapper = inventoryMapper;
        this.retryHandler = retryHandler;
        this.eventPublisher = eventPublisher;
    }

    /**
     * Creates inventory for a new product code, ignoring existing or concurrently created codes.
     * Existing codes include deleted inventory, which is not restored. A deleted product DTO soft
     * deletes active inventory; absent or already deleted inventory is left unchanged.
     *
     * <p>Reads are executed via jOOQ and writes via Spring Data JPA.
     *
     * <p>Integrity failures propagate when the product code is still absent after the failed
     * insert. Other persistence failures, including deletion failures, propagate.
     */
    @Override
    public void manage(ProductDto productDto) {
        try {
            retryHandler.executeWithRetry(() -> {
                manageAttempt(productDto);
                return null;
            });
        } catch (DataIntegrityViolationException ex) {
            if (productDto.isDeleted()
                    || inventoryJOOQRepository.findByProductCode(productDto.code()).isEmpty()) {
                throw ex;
            }
            // A concurrent create committed; ignore the duplicate after rollback.
        }
    }

    private void manageAttempt(ProductDto productDto) {
        String productCode = productDto.code();
        if (productDto.isDeleted()) {
            // Read via jOOQ
            Optional<InventoryRecord> recordOpt =
                    inventoryJOOQRepository.findByProductCode(productCode);
            if (recordOpt.isPresent()) {
                InventoryRecord record = recordOpt.get();
                if (Boolean.TRUE.equals(record.getDeleted())) {
                    log.info("Inventory already deleted for productCode: {}", productCode);
                    return;
                }
                Inventory inventory = inventoryMapper.toEntity(record);
                inventory.markDeleted();
                saveAndPublish(inventory);
                log.info("Soft deleted inventory for productCode: {}", productCode);
            } else {
                log.info("No inventory found to soft delete for productCode: {}", productCode);
            }
            return;
        }

        // Avoid inserting duplicate inventory records when retries or duplicate events arrive (read
        // via jOOQ)
        if (this.inventoryJOOQRepository.findByProductCode(productCode).isPresent()) {
            return;
        }

        Inventory inventory = new Inventory().setProductCode(productCode);
        saveAndPublish(inventory);
    }

    private void saveAndPublish(Inventory inventory) {
        inventory.advanceAvailabilityRevision();
        Inventory saved = inventoryRepository.save(inventory);
        Assert.notNull(eventPublisher, () -> "EventPublisher cant be call");
        publishEvent(saved, eventPublisher);
    }

    static void publishEvent(Inventory saved, ApplicationEventPublisher eventPublisher) {
        String tenantId =
                !saved.getTenantId().isBlank()
                        ? saved.getTenantId()
                        : TenantContext.getTenantId().orElse("default");
        int projectedQty = saved.isDeleted() ? 0 : Math.max(0, saved.getAvailableQuantity());
        eventPublisher.publishEvent(
                new InventoryAvailabilityEvent(
                        tenantId,
                        saved.getProductCode(),
                        projectedQty,
                        saved.getAvailabilityRevision()));
    }
}
