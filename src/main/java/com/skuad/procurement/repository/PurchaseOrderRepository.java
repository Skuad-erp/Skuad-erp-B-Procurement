package com.skuad.procurement.repository;

import com.skuad.procurement.dto.PurchaseOrderSummaryResponse;
import com.skuad.procurement.entity.PurchaseOrder;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, Long> {

    String DELAYED_ORDER_CONDITION = "po.status = 'CONFIRMED' AND po.expected_arrival_date < :today";

    String MATCHING_ORDERS = """
            FROM purchase_orders po
            JOIN vendors v ON v.id = po.vendor_id
            WHERE po.created_at >= :startInclusive
              AND po.created_at < :endExclusive
              AND po.status IN (:statuses)
              AND (:vendorCode = '' OR v.vendor_code = :vendorCode)
              AND (NOT :delayed OR (
            """ + DELAYED_ORDER_CONDITION + """
              ))
              AND (:keyword = ''
                   OR strpos(lower(po.po_number), lower(:keyword)) > 0
                   OR strpos(lower(po.vendor_name_snapshot), lower(:keyword)) > 0)
            """;

    Optional<PurchaseOrder> findByPoNumber(String poNumber);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<PurchaseOrder> findForUpdateByPoNumber(String poNumber);

    @Query(value = "SELECT nextval('purchase_order_number_seq')", nativeQuery = true)
    long nextPurchaseOrderSequence();

    @Query(value = """
            WITH matched AS (
                SELECT po.id, po.po_number, v.vendor_code, po.vendor_name_snapshot,
                       po.created_at, po.expected_arrival_date, po.status
            """ + MATCHING_ORDERS + """
            )
            SELECT po.po_number AS "poNumber",
                   po.vendor_code AS "vendorCode",
                   po.vendor_name_snapshot AS "vendorName",
                   po.created_at AS "createdAt",
                   po.expected_arrival_date AS "expectedArrivalDate",
                   totals.line_count AS "lineCount",
                   CASE WHEN totals.unit_count = 1 THEN totals.quantity END AS "totalQuantity",
                   CASE WHEN totals.unit_count = 1 THEN totals.unit END AS "totalQuantityUnit",
                   totals.amount AS "totalAmount",
                   po.status AS "status"
            FROM matched po
            CROSS JOIN LATERAL (
                SELECT count(*) AS line_count,
                       count(DISTINCT pol.unit_snapshot) AS unit_count,
                       sum(pol.ordered_quantity) AS quantity,
                       min(pol.unit_snapshot) AS unit,
                       coalesce(sum(pol.unit_price_snapshot * pol.ordered_quantity), 0) AS amount
                FROM purchase_order_lines pol
                WHERE pol.po_id = po.id
            ) totals
            ORDER BY
                CASE WHEN :sortBy = 'createdAt' AND :sortDirection = 'asc'
                     THEN po.created_at END ASC,
                CASE WHEN :sortBy = 'createdAt' AND :sortDirection = 'desc'
                     THEN po.created_at END DESC,
                CASE WHEN :sortBy = 'expectedArrivalDate' AND :sortDirection = 'asc'
                     THEN po.expected_arrival_date END ASC NULLS LAST,
                CASE WHEN :sortBy = 'expectedArrivalDate' AND :sortDirection = 'desc'
                     THEN po.expected_arrival_date END DESC NULLS LAST,
                CASE WHEN :sortBy = 'totalAmount' AND :sortDirection = 'asc'
                     THEN totals.amount END ASC,
                CASE WHEN :sortBy = 'totalAmount' AND :sortDirection = 'desc'
                     THEN totals.amount END DESC,
                po.po_number ASC
            LIMIT :pageSize OFFSET :offset
            """, nativeQuery = true)
    List<PurchaseOrderListRow> findListRows(
            @Param("startInclusive") LocalDateTime startInclusive,
            @Param("endExclusive") LocalDateTime endExclusive,
            @Param("statuses") List<String> statuses,
            @Param("vendorCode") String vendorCode,
            @Param("keyword") String keyword,
            @Param("delayed") boolean delayed,
            @Param("today") LocalDate today,
            @Param("sortBy") String sortBy,
            @Param("sortDirection") String sortDirection,
            @Param("pageSize") int pageSize,
            @Param("offset") long offset
    );

    @Query(value = "SELECT count(*) " + MATCHING_ORDERS, nativeQuery = true)
    long countListRows(
            @Param("startInclusive") LocalDateTime startInclusive,
            @Param("endExclusive") LocalDateTime endExclusive,
            @Param("statuses") List<String> statuses,
            @Param("vendorCode") String vendorCode,
            @Param("keyword") String keyword,
            @Param("delayed") boolean delayed,
            @Param("today") LocalDate today
    );
    @Query(value = """
            SELECT count(*) AS "totalCount",
                   count(*) FILTER (WHERE po.status = 'DRAFT') AS "draftCount",
                   count(*) FILTER (WHERE po.status = 'CONFIRMED') AS "confirmedCount",
                   count(*) FILTER (
                       WHERE
            """ + DELAYED_ORDER_CONDITION + """
                   ) AS "delayedCount"
            FROM purchase_orders po
            WHERE po.created_at >= :startInclusive
              AND po.created_at < :endExclusive
              AND po.status <> 'CANCELED'
            """, nativeQuery = true)
    PurchaseOrderSummaryResponse findSummary(
            @Param("startInclusive") LocalDateTime startInclusive,
            @Param("endExclusive") LocalDateTime endExclusive,
            @Param("today") LocalDate today
    );
    @Query(value = """
        SELECT count(*) AS "confirmedCount",
               count(*) FILTER (
                   WHERE po.expected_arrival_date BETWEEN :today AND :dueThrough
               ) AS "dueWithin7DaysCount",
               count(*) FILTER (
                   WHERE po.expected_arrival_date < :today
               ) AS "delayedCount"
        FROM purchase_orders po
        WHERE po.status = 'CONFIRMED'
        """, nativeQuery = true)
    DashboardCounts findDashboardCounts(
            @Param("today") LocalDate today,
            @Param("dueThrough") LocalDate dueThrough
    );

    @Query(value = """
        SELECT po.po_number AS "poNumber",
               po.target_warehouse_code AS "targetWarehouseCode",
               po.expected_arrival_date AS "expectedArrivalDate",
               (array_agg(pol.name_snapshot ORDER BY pol.line_no))[1] AS "firstItemName",
               count(pol.id) AS "lineCount"
        FROM purchase_orders po
        LEFT JOIN purchase_order_lines pol ON pol.po_id = po.id
        WHERE po.status = 'CONFIRMED'
          AND po.expected_arrival_date < :today
        GROUP BY po.id, po.po_number, po.target_warehouse_code, po.expected_arrival_date
        ORDER BY po.expected_arrival_date ASC, po.po_number ASC
        """, nativeQuery = true)
    List<DelayedDashboardOrderRow> findDelayedDashboardOrders(@Param("today") LocalDate today);

    interface DashboardCounts {
        long getConfirmedCount();
        long getDueWithin7DaysCount();
        long getDelayedCount();
    }

    interface DelayedDashboardOrderRow {
        String getPoNumber();
        String getTargetWarehouseCode();
        LocalDate getExpectedArrivalDate();
        String getFirstItemName();
        long getLineCount();
    }
}
