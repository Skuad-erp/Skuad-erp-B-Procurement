package com.skuad.procurement.service;

import com.skuad.procurement.dto.*;
import com.skuad.procurement.entity.*;
import com.skuad.procurement.exception.PurchaseOrderNotFoundException;
import com.skuad.procurement.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Service
@Profile("postgres")
@RequiredArgsConstructor
public class PurchaseOrderService {

    private final PurchaseOrderRepository purchaseOrderRepository;
    private final PurchaseOrderLineRepository purchaseOrderLineRepository;
    private final VendorRepository vendorRepository;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PurchaseOrderDetailResponse getPurchaseOrder(String poNumber) {
        PurchaseOrder order = purchaseOrderRepository.findByPoNumber(poNumber)
                .orElseThrow(PurchaseOrderNotFoundException::new);

        Vendor vendor = vendorRepository.findById(order.getVendorId())
                .orElseThrow(() -> new IllegalStateException("구매 주문에 연결된 공급사를 찾을 수 없습니다."));

        List<PurchaseOrderLine> orderLines =
                purchaseOrderLineRepository.findAllByPoIdOrderByLineNoAsc(order.getId());

        List<PurchaseOrderLineResponse> lines = new ArrayList<>();
        BigDecimal totalAmount = BigDecimal.ZERO;

        for (PurchaseOrderLine line : orderLines) {
            BigDecimal unitPrice = line.getUnitPriceSnapshot();
            BigDecimal lineAmount = unitPrice.multiply(BigDecimal.valueOf(line.getOrderedQuantity()));

            lines.add(new PurchaseOrderLineResponse(
                    line.getLineNo(),
                    line.getSku(),
                    line.getNameSnapshot(),
                    line.getUnitSnapshot(),
                    unitPrice,
                    line.getOrderedQuantity(),
                    line.getReceivedQuantity(),
                    lineAmount
            ));

            totalAmount = totalAmount.add(lineAmount);
        }

        return new PurchaseOrderDetailResponse(
                order.getPoNumber(),
                vendor.getVendorCode(),
                order.getVendorNameSnapshot(),
                order.getTargetWarehouseCode(),
                order.getStatus(),
                order.getExpectedArrivalDate(),
                order.getNote(),
                order.getCreatedBy(),
                order.getCreatedAt(),
                order.getConfirmedBy(),
                order.getConfirmedDate(),
                order.getConfirmedAt(),
                order.getReceivedBy(),
                order.getReceivedDate(),
                order.getReceivedAt(),
                totalAmount,
                List.copyOf(lines)
        );
    }
}
