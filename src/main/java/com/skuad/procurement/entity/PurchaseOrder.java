package com.skuad.procurement.entity;

import com.skuad.procurement.exception.PurchaseOrderStatusConflictException;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "purchase_orders")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PurchaseOrder {

    public static final String RECEIPT_CHANGE_TYPE = "PO_RECEIVE";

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

    @Column(name = "created_by_name_snapshot", columnDefinition = "text")
    private String createdByNameSnapshot;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "confirmed_by", length = 32)
    private String confirmedBy;

    @Column(name = "confirmed_by_name_snapshot", columnDefinition = "text")
    private String confirmedByNameSnapshot;

    @Column(name = "confirmed_at")
    private LocalDateTime confirmedAt;

    @Column(name = "confirmed_date")
    private LocalDate confirmedDate;

    @Column(name = "expected_arrival_date")
    private LocalDate expectedArrivalDate;

    @Column(name = "received_by", length = 32)
    private String receivedBy;

    @Column(name = "received_by_name_snapshot", columnDefinition = "text")
    private String receivedByNameSnapshot;

    @Column(name = "received_at")
    private LocalDateTime receivedAt;

    @Column(name = "received_date")
    private LocalDate receivedDate;

    @Column(name = "inventory_change_type", length = 20)
    private String inventoryChangeType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "inventory_request", columnDefinition = "jsonb")
    private String inventoryRequest;

    @Column(name = "receipt_retry_started", nullable = false)
    private boolean receiptRetryStarted;

    @Column(name = "receipt_retry_unresolved", nullable = false)
    private boolean receiptRetryUnresolved;

    @Column(name = "receipt_cancellation_pending", nullable = false)
    private boolean receiptCancellationPending;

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

    public void confirm(String confirmedBy, String confirmedByName, LocalDateTime confirmedAt) {
        if (this.status != PurchaseOrderStatus.DRAFT) {
            throw new PurchaseOrderStatusConflictException(
                    "초안 상태의 구매 주문만 확정할 수 있습니다.");
        }

        this.status = PurchaseOrderStatus.CONFIRMED;
        this.confirmedBy = confirmedBy;
        this.confirmedByNameSnapshot = confirmedByName;
        this.confirmedAt = confirmedAt;
        this.confirmedDate = confirmedAt.toLocalDate();
        this.version++;
    }

    public void startReceipt(String requestJson) {
        if (this.status != PurchaseOrderStatus.CONFIRMED || this.inventoryChangeType != null) {
            throw new PurchaseOrderStatusConflictException("새 입고 요청을 시작할 수 없는 주문입니다.");
        }

        this.inventoryChangeType = RECEIPT_CHANGE_TYPE;
        this.inventoryRequest = requestJson;
    }

    public void completeReceipt(String receivedBy, String receivedByName, LocalDate receivedDate,
                                LocalDateTime receivedAt) {
        if (this.status != PurchaseOrderStatus.CONFIRMED
                || !RECEIPT_CHANGE_TYPE.equals(this.inventoryChangeType)) {
            throw new PurchaseOrderStatusConflictException("진행 중인 입고 요청만 완료할 수 있습니다.");
        }

        this.receivedBy = receivedBy;
        this.receivedByNameSnapshot = receivedByName;
        this.receivedDate = receivedDate;
        this.receivedAt = receivedAt;
        this.status = PurchaseOrderStatus.RECEIVED;
        this.version++;
        clearReceiptProgress();
    }

    public void markReceiptRetryStarted() {
        this.receiptRetryStarted = true;
    }

    public void markReceiptRetryUnresolved() {
        this.receiptRetryUnresolved = true;
    }

    public void discardReceipt() {
        if (this.status != PurchaseOrderStatus.CONFIRMED
                || !RECEIPT_CHANGE_TYPE.equals(this.inventoryChangeType)) {
            throw new PurchaseOrderStatusConflictException("진행 중인 입고 요청만 해제할 수 있습니다.");
        }
        if (this.receiptCancellationPending) {
            throw new PurchaseOrderStatusConflictException("입고 미반영 확정이 진행 중인 구매 주문입니다.");
        }
        clearReceiptProgress();
    }

    public void startReceiptCancellation() {
        if (this.status != PurchaseOrderStatus.CONFIRMED
                || !RECEIPT_CHANGE_TYPE.equals(this.inventoryChangeType)
                || this.inventoryRequest == null) {
            throw new PurchaseOrderStatusConflictException("입고 결과를 확인 중인 확정 주문만 처리할 수 있습니다.");
        }
        if (!this.receiptRetryUnresolved) {
            throw new PurchaseOrderStatusConflictException("입고 결과를 확인 중입니다. 먼저 입고 처리를 다시 시도해 주세요.");
        }
        this.receiptCancellationPending = true;
    }

    public void cancelVoidedReceipt() {
        if (!this.receiptCancellationPending) {
            throw new PurchaseOrderStatusConflictException("입고 미반영 확정이 진행 중인 주문만 취소할 수 있습니다.");
        }
        clearReceiptProgress();
        cancel();
    }

    private void clearReceiptProgress() {
        this.inventoryChangeType = null;
        this.inventoryRequest = null;
        this.receiptRetryStarted = false;
        this.receiptRetryUnresolved = false;
        this.receiptCancellationPending = false;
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
            String createdByNameSnapshot,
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
        this.createdByNameSnapshot = createdByNameSnapshot;
        this.createdAt = createdAt;
        this.expectedArrivalDate = expectedArrivalDate;
        this.note = note;
    }
}
