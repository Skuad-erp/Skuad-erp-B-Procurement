package com.skuad.procurement.entity;

import com.skuad.procurement.exception.PurchaseOrderStatusConflictException;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "purchase_orders")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PurchaseOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "po_number", nullable = false, length = 40)
    private String poNumber;

    @Column(name = "vendor_id", nullable = false)
    private Long vendorId;

    @Column(name = "vendor_name_snapshot", nullable = false, length = 200)
    private String vendorNameSnapshot;

    @Column(name = "target_warehouse_code", nullable = false, length = 32)
    private String targetWarehouseCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private PurchaseOrderStatus status;

    @Column(nullable = false)
    private long version;

    @Column(name = "created_by", nullable = false, length = 32)
    private String createdBy;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "confirmed_by", length = 32)
    private String confirmedBy;

    @Column(name = "confirmed_at")
    private LocalDateTime confirmedAt;

    @Column(name = "confirmed_date")
    private LocalDate confirmedDate;

    @Column(name = "expected_arrival_date")
    private LocalDate expectedArrivalDate;

    @Column(name = "received_by", length = 32)
    private String receivedBy;

    @Column(name = "received_at")
    private LocalDateTime receivedAt;

    @Column(name = "received_date")
    private LocalDate receivedDate;

    @Column(name = "inventory_change_type", length = 20)
    private String inventoryChangeType;

    @Column(length = 500)
    private String note;

    public void updateDraft(Vendor vendor, String targetWarehouseCode,
                            LocalDate expectedArrivalDate, String note) {
        if (!this.vendorId.equals(vendor.getId())) {
            this.vendorId = vendor.getId();
            this.vendorNameSnapshot = vendor.getName();
        }
        this.targetWarehouseCode = targetWarehouseCode;
        this.expectedArrivalDate = expectedArrivalDate;
        this.note = note;
        // 품목만 바뀌어도 같은 화면에서 연 요청을 구분할 수 있도록 주문 버전을 올린다.
        this.version++;
    }

    public void confirm(String confirmedBy, LocalDateTime confirmedAt) {
        if (this.status != PurchaseOrderStatus.DRAFT) {
            throw new PurchaseOrderStatusConflictException(
                    "초안 상태의 구매 주문만 확정할 수 있습니다.");
        }

        this.status = PurchaseOrderStatus.CONFIRMED;
        this.confirmedBy = confirmedBy;
        this.confirmedAt = confirmedAt;
        this.confirmedDate = confirmedAt.toLocalDate();
        this.version++;
    }

    public void cancel() {
        if (this.status != PurchaseOrderStatus.DRAFT
                && this.status != PurchaseOrderStatus.CONFIRMED) {
            throw new PurchaseOrderStatusConflictException(
                    "초안 또는 확정 상태의 구매 주문만 취소할 수 있습니다.");
        }

        if (this.inventoryChangeType != null) {
            throw new PurchaseOrderStatusConflictException(
                    "입고가 진행 중이거나 결과가 확인되지 않아 구매 주문을 취소할 수 없습니다.");
        }

        this.status = PurchaseOrderStatus.CANCELED;
        this.version++;
    }

    @Builder
    private PurchaseOrder(
            String poNumber,
            Vendor vendor,
            String targetWarehouseCode,
            String createdBy,
            LocalDateTime createdAt,
            LocalDate expectedArrivalDate,
            String note
    ) {
        this.poNumber = poNumber;
        this.vendorId = vendor.getId();
        this.vendorNameSnapshot = vendor.getName();
        this.targetWarehouseCode = targetWarehouseCode;
        this.status = PurchaseOrderStatus.DRAFT;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
        this.expectedArrivalDate = expectedArrivalDate;
        this.note = note;
    }
}
