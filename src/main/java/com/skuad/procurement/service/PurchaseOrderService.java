package com.skuad.procurement.service;

import com.skuad.procurement.dto.*;
import com.skuad.procurement.entity.*;
import com.skuad.procurement.exception.InvalidPurchaseOrderDateRangeException;
import com.skuad.procurement.exception.PurchaseOrderNotFoundException;
import com.skuad.procurement.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

@Service
@Profile("postgres")
@RequiredArgsConstructor
public class PurchaseOrderService {

    private static final ZoneId SEOUL_ZONE = ZoneId.of("Asia/Seoul");
    private static final int DEFAULT_LOOKBACK_DAYS = 90;

    private static final LocalDate MIN_LIST_DATE = LocalDate.of(1, 1, 1);
    private static final LocalDate MAX_LIST_DATE = LocalDate.of(9999, 12, 31);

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
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<PurchaseOrderListItemResponse> listPurchaseOrders(PurchaseOrderListRequest request) {
        validateListDate("startDate", request.startDate());
        validateListDate("endDate", request.endDate());

        LocalDate today = LocalDate.now(SEOUL_ZONE);
        LocalDate endDate = request.endDate() == null ? today : request.endDate();
        LocalDate startDate = request.startDate();
        if (startDate == null) {
            startDate = endDate.minusDays(DEFAULT_LOOKBACK_DAYS);
            if (startDate.isBefore(MIN_LIST_DATE)) {
                startDate = MIN_LIST_DATE;
            }
        }

        String dateRangeField = request.endDate() == null ? "startDate" : "endDate";
        if (startDate.isAfter(endDate)) {
            throw new InvalidPurchaseOrderDateRangeException(dateRangeField, "시작일은 종료일보다 늦을 수 없습니다.");
        }
        if (ChronoUnit.DAYS.between(startDate, endDate) > 365) {
            throw new InvalidPurchaseOrderDateRangeException(dateRangeField, "조회 기간은 최대 365일입니다.");
        }

        LocalDateTime startInclusive = startDate.atStartOfDay();
        LocalDateTime endExclusive = endDate.plusDays(1).atStartOfDay();

        List<PurchaseOrderStatus> requestedStatuses = request.statuses();
        List<String> statuses = requestedStatuses == null || requestedStatuses.isEmpty()
                ? List.of(PurchaseOrderStatus.DRAFT.name(),
                PurchaseOrderStatus.CONFIRMED.name(),
                PurchaseOrderStatus.RECEIVED.name())
                : requestedStatuses.stream().map(PurchaseOrderStatus::name).toList();

        String vendorCode = request.vendorCode() == null ? "" : request.vendorCode();
        String keyword = request.keyword() == null ? "" : request.keyword().strip();
        int pageSize = Integer.parseInt(request.size());
        long offset = (request.page() - 1L) * pageSize;

        long totalCount = purchaseOrderRepository.countListRows(
                startInclusive, endExclusive, statuses, vendorCode, keyword);
        int totalPages = Math.toIntExact(totalCount / pageSize + (totalCount % pageSize == 0 ? 0 : 1));

        if (offset >= totalCount) {
            return new PageResponse<>(List.of(), totalCount, totalPages);
        }

        List<PurchaseOrderListRow> rows = purchaseOrderRepository.findListRows(
                startInclusive, endExclusive, statuses, vendorCode, keyword,
                request.sortBy(), request.sortDirection(), pageSize, offset);

        List<PurchaseOrderListItemResponse> items = new ArrayList<>();
        for (PurchaseOrderListRow row : rows) {
            PurchaseOrderStatus status = PurchaseOrderStatus.valueOf(row.getStatus());
            LocalDate arrivalDate = row.getExpectedArrivalDate();
            boolean delayed = status == PurchaseOrderStatus.CONFIRMED
                    && arrivalDate != null && arrivalDate.isBefore(today);

            items.add(new PurchaseOrderListItemResponse(
                    row.getPoNumber(),
                    row.getVendorCode(),
                    row.getVendorName(),
                    row.getCreatedAt(),
                    arrivalDate,
                    Math.toIntExact(row.getLineCount()),
                    row.getTotalQuantity(),
                    row.getTotalQuantityUnit(),
                    row.getTotalAmount(),
                    status,
                    delayed
            ));
        }

        return new PageResponse<>(List.copyOf(items), totalCount, totalPages);
    }

    @Transactional(readOnly = true)
    public PurchaseOrderSummaryResponse getPurchaseOrderSummary() {
        LocalDate today = LocalDate.now(SEOUL_ZONE);
        LocalDateTime startInclusive = today.minusDays(DEFAULT_LOOKBACK_DAYS).atStartOfDay();
        LocalDateTime endExclusive = today.plusDays(1).atStartOfDay();

        return purchaseOrderRepository.findSummary(startInclusive, endExclusive, today);
    }

    private static void validateListDate(String field, LocalDate date) {
        if (date != null && (date.isBefore(MIN_LIST_DATE) || date.isAfter(MAX_LIST_DATE))) {
            throw new InvalidPurchaseOrderDateRangeException(
                    field, "조회 날짜는 0001-01-01부터 9999-12-31까지 입력할 수 있습니다.");
        }
    }
}
