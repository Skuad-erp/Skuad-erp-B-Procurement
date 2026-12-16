package com.skuad.procurement.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

@Entity
@Table(name = "purchase_order_lines")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PurchaseOrderLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "po_id", nullable = false)
    private Long poId;

    @Column(name = "line_no", nullable = false)
    private Integer lineNo;

    @Column(nullable = false, length = 64)
    private String sku;

    @Column(name = "name_snapshot", nullable = false, length = 200)
    private String nameSnapshot;

    @Column(name = "unit_snapshot", nullable = false, length = 8)
    private String unitSnapshot;

    @Column(name = "unit_price_snapshot", nullable = false, precision = 19, scale = 2)
    private BigDecimal unitPriceSnapshot;

    @Column(name = "ordered_quantity", nullable = false)
    private Integer orderedQuantity;

    @Column(name = "received_quantity", nullable = false)
    private Integer receivedQuantity;

    public void updateOrderedQuantity(int orderedQuantity) {
        this.orderedQuantity = orderedQuantity;
    }

    public void receiveAll() {
        this.receivedQuantity = this.orderedQuantity;
    }

    @Builder
    private PurchaseOrderLine(
            Long poId,
            Integer lineNo,
            String sku,
            String nameSnapshot,
            String unitSnapshot,
            BigDecimal unitPriceSnapshot,
            Integer orderedQuantity
    ) {
        this.poId = poId;
        this.lineNo = lineNo;
        this.sku = sku;
        this.nameSnapshot = nameSnapshot;
        this.unitSnapshot = unitSnapshot;
        this.unitPriceSnapshot = unitPriceSnapshot;
        this.orderedQuantity = orderedQuantity;
        this.receivedQuantity = 0;
    }
}
