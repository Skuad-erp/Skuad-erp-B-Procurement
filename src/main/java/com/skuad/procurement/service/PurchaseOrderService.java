package com.skuad.procurement.service;

import com.skuad.procurement.dto.PurchaseOrderDashboardResponse.DelayedOrder;
import com.skuad.procurement.repository.PurchaseOrderRepository.DashboardCounts;
import com.skuad.procurement.repository.PurchaseOrderRepository.DelayedDashboardOrderRow;

import com.skuad.procurement.client.inventory.InventoryStockChangeClient;
import com.skuad.procurement.client.inventory.InventoryStockChangeClient.StockChangeRejectedException;
import com.skuad.procurement.client.inventory.InventoryStockChangeClient.StockChangeUnavailableException;
import com.skuad.procurement.client.inventory.InventoryStockChangeRequest;
import com.skuad.procurement.client.inventory.InventoryStockChangeRequest.Actor;
import com.skuad.procurement.client.inventory.InventoryStockChangeResponse;
import com.skuad.procurement.client.inventory.InventoryStockChangeResultResponse;
import com.skuad.procurement.client.inventory.InventoryStockChangeResultResponse.Status;
import com.skuad.procurement.client.inventory.InventoryWarehouseClient;
import com.skuad.procurement.client.inventory.InventoryWarehouseClient.WarehouseLookupUnavailableException;
import com.skuad.procurement.client.inventory.InventoryWarehouseResponse;
import com.skuad.procurement.client.item.ItemLookupClient;
import com.skuad.procurement.client.item.ItemLookupClient.ItemLookupUnavailableException;
import com.skuad.procurement.client.item.ItemLookupResponse;
import com.skuad.procurement.client.item.ItemLookupResponse.LookupItem;
import com.skuad.procurement.dto.*;
import com.skuad.procurement.dto.PurchaseOrderUpdateRequest.Field;
import com.skuad.procurement.entity.*;
import com.skuad.procurement.exception.InvalidPurchaseOrderDateRangeException;
import com.skuad.procurement.exception.InvalidPurchaseOrderInputException;
import com.skuad.procurement.exception.PurchaseOrderNotFoundException;
import com.skuad.procurement.exception.PurchaseOrderStatusConflictException;
import com.skuad.procurement.exception.PurchaseOrderVersionConflictException;
import com.skuad.procurement.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.regex.Pattern;

@Service
@Profile("postgres")
@RequiredArgsConstructor
@Slf4j
public class PurchaseOrderService {

    private static final ZoneId SEOUL_ZONE = ZoneId.of("Asia/Seoul");
    private static final int DEFAULT_LIST_PERIOD_DAYS = 90;
    private static final int MAX_LIST_PERIOD_DAYS = 365;
    private static final Pattern SKU_PATTERN = Pattern.compile("[A-Z0-9-]{1,50}");

    private static final LocalDate MIN_LIST_DATE = LocalDate.of(1, 1, 1);
    private static final LocalDate MAX_LIST_DATE = LocalDate.of(9999, 12, 31);

    private final PurchaseOrderRepository purchaseOrderRepository;
    private final PurchaseOrderLineRepository purchaseOrderLineRepository;
    private final VendorRepository vendorRepository;
    private final Optional<InventoryWarehouseClient> inventoryWarehouseClient;
    private final Optional<InventoryStockChangeClient> inventoryStockChangeClient;
    private final Optional<ItemLookupClient> itemLookupClient;
    private final PlatformTransactionManager transactionManager;
    private final JsonMapper jsonMapper;
    private final Set<String> activeReceiptOrders = ConcurrentHashMap.newKeySet();

    public PurchaseOrderCreateResponse createDraft(
            PurchaseOrderCreateRequest request, String createdBy, String createdByName
    ) {
        LocalDateTime createdAt = LocalDateTime.now(SEOUL_ZONE);
        validateDraftExpectedArrivalDate(request.expectedArrivalDate(), createdAt.toLocalDate());

        List<PurchaseOrderCreateRequest.Line> lines = normalizeDraftLines(request.lines());
        String warehouseCode = requireActiveHqWarehouse(request.targetWarehouseCode());
        Map<String, LookupItem> itemsBySku = lookupDraftItems(lines, Set.of());

        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        return transaction.execute(status -> {
            Vendor vendor = findActiveVendor(request.vendorCode());
            PurchaseOrder order = purchaseOrderRepository.save(PurchaseOrder.builder()
                    .poNumber(generatePurchaseOrderNumber(createdAt))
                    .vendor(vendor)
                    .targetWarehouseCode(warehouseCode)
                    .createdBy(createdBy)
                    .createdByNameSnapshot(createdByName)
                    .createdAt(createdAt)
                    .expectedArrivalDate(request.expectedArrivalDate())
                    .note(request.note())
                    .build());

            List<PurchaseOrderLine> orderLines = new ArrayList<>(lines.size());
            for (int index = 0; index < lines.size(); index++) {
                PurchaseOrderCreateRequest.Line line = lines.get(index);
                LookupItem item = itemsBySku.get(line.sku());

                orderLines.add(newOrderLine(order.getId(), index + 1, line, item));
            }
            purchaseOrderLineRepository.saveAll(orderLines);

            return new PurchaseOrderCreateResponse(order.getPoNumber(), order.getStatus());
        });
    }

    public PurchaseOrderDetailResponse updateDraft(String poNumber, PurchaseOrderUpdateRequest request) {
        long version = request.getVersion();
        boolean updatesLines = request.hasField(Field.LINES);
        DraftSnapshot snapshot = readDraftSnapshot(poNumber, version, updatesLines);

        String vendorCode = request.hasField(Field.VENDOR_CODE)
                ? requireUpdateCode(request.getVendorCode(), "vendorCode", "공급사 코드를 입력해 주세요.")
                : null;
        String targetWarehouseCode = request.hasField(Field.TARGET_WAREHOUSE_CODE)
                ? requireUpdateCode(request.getTargetWarehouseCode(), "targetWarehouseCode",
                        "납품 창고 코드를 입력해 주세요.")
                : snapshot.targetWarehouseCode();

        if (request.hasField(Field.EXPECTED_ARRIVAL_DATE)) {
            validateDraftExpectedArrivalDate(request.getExpectedArrivalDate(), LocalDate.now(SEOUL_ZONE));
        }

        if (updatesLines && request.getLines() == null) {
            throw new InvalidPurchaseOrderInputException("lines", "품목은 배열로 입력해 주세요.");
        }

        List<PurchaseOrderCreateRequest.Line> requestedLines = updatesLines
                ? normalizeDraftLines(request.getLines()) : List.of();

        // 외부 응답을 기다리는 동안 주문 행을 잠그지 않는다.
        String warehouseCode = requireActiveHqWarehouse(targetWarehouseCode);
        Map<String, LookupItem> newItemsBySku = lookupDraftItems(requestedLines, snapshot.savedSkus());

        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        return transaction.execute(status -> {
            PurchaseOrder order = purchaseOrderRepository.findForUpdateByPoNumber(poNumber)
                    .orElseThrow(PurchaseOrderNotFoundException::new);
            requireEditableVersion(order, version);

            Vendor vendor = vendorCode == null ? findActiveVendorById(order.getVendorId()) : findActiveVendor(vendorCode);
            LocalDate expectedArrivalDate = request.hasField(Field.EXPECTED_ARRIVAL_DATE)
                    ? request.getExpectedArrivalDate() : order.getExpectedArrivalDate();
            String note = request.hasField(Field.NOTE) ? request.getNote() : order.getNote();
            order.updateDraft(vendor, warehouseCode, expectedArrivalDate, note);

            List<PurchaseOrderLine> resultLines =
                    purchaseOrderLineRepository.findAllByPoIdOrderByLineNoAsc(order.getId());
            if (updatesLines) {
                Map<String, PurchaseOrderLine> existingBySku = new HashMap<>();
                for (PurchaseOrderLine line : resultLines) {
                    existingBySku.put(line.getSku(), line);
                }
                resultLines = applyDraftLines(order.getId(), requestedLines, resultLines, existingBySku, newItemsBySku);
            }
            return toDetailResponse(order, vendor, resultLines);
        });
    }

    public PurchaseOrderDetailResponse confirmDraft(String poNumber, String confirmedBy, String confirmedByName) {
        ConfirmationSnapshot snapshot = readConfirmationSnapshot(poNumber);

        requireActiveHqWarehouse(snapshot.targetWarehouseCode());
        validateConfirmationItems(snapshot.skus());

        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        return transaction.execute(status -> {
            PurchaseOrder order = purchaseOrderRepository.findForUpdateByPoNumber(poNumber)
                    .orElseThrow(PurchaseOrderNotFoundException::new);
            requireDraftForConfirmation(order);
            if (order.getVersion() != snapshot.version()) {
                throw new PurchaseOrderVersionConflictException();
            }

            Vendor vendor = findActiveVendorById(order.getVendorId());
            List<PurchaseOrderLine> orderLines =
                    purchaseOrderLineRepository.findAllByPoIdOrderByLineNoAsc(order.getId());

            LocalDateTime confirmedAt = LocalDateTime.now(SEOUL_ZONE);
            validateConfirmationArrivalDate(order.getExpectedArrivalDate(), confirmedAt.toLocalDate());
            order.confirm(confirmedBy, confirmedByName, confirmedAt);

            return toDetailResponse(order, vendor, orderLines);
        });
    }

    private ConfirmationSnapshot readConfirmationSnapshot(String poNumber) {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setReadOnly(true);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);

        return transaction.execute(status -> {
            PurchaseOrder order = purchaseOrderRepository.findByPoNumber(poNumber)
                    .orElseThrow(PurchaseOrderNotFoundException::new);
            requireDraftForConfirmation(order);
            validateConfirmationArrivalDate(order.getExpectedArrivalDate(), LocalDate.now(SEOUL_ZONE));

            if (order.getNote() != null && order.getNote().length() > 500) {
                throw new InvalidPurchaseOrderInputException("note", "메모는 500자 이하여야 합니다.");
            }

            List<PurchaseOrderLine> orderLines =
                    purchaseOrderLineRepository.findAllByPoIdOrderByLineNoAsc(order.getId());
            if (orderLines.isEmpty() || orderLines.size() > 100) {
                throw new InvalidPurchaseOrderInputException("lines", "확정하려면 품목이 1~100줄이어야 합니다.");
            }

            List<String> skus = orderLines.stream()
                    .map(PurchaseOrderLine::getSku)
                    .toList();
            return new ConfirmationSnapshot(order.getVersion(), order.getTargetWarehouseCode(), skus);
        });
    }

    private static void requireDraftForConfirmation(PurchaseOrder order) {
        if (order.getStatus() != PurchaseOrderStatus.DRAFT) {
            throw new PurchaseOrderStatusConflictException("초안 상태의 구매 주문만 확정할 수 있습니다.");
        }
    }

    private static void validateConfirmationArrivalDate(LocalDate expectedArrivalDate, LocalDate today) {
        if (expectedArrivalDate == null) {
            throw new InvalidPurchaseOrderInputException("expectedArrivalDate", "도착 예정일을 입력해 주세요.");
        }
        validateDraftExpectedArrivalDate(expectedArrivalDate, today);
    }

    public PurchaseOrderDetailResponse receivePurchaseOrder(
            String poNumber,
            PurchaseOrderReceiveRequest request,
            InventoryStockChangeRequest.Actor actor
    ) {
        InventoryStockChangeClient client = requireStockChangeClient();

        if (!activeReceiptOrders.add(poNumber)) {
            throw new PurchaseOrderStatusConflictException("이미 입고 처리 중인 구매 주문입니다.");
        }

        try {
            PreparedReceipt prepared = prepareReceipt(poNumber, request, actor);
            InventoryStockChangeRequest firstRequest =
                    jsonMapper.readValue(prepared.requestJson(), InventoryStockChangeRequest.class);

            try {
                return applyPreparedReceipt(client, prepared, firstRequest);
            } catch (StockChangeRejectedException rejection) {
                if (rejection.getHttpStatus() == 409 && "STOCK_CHANGE_VOIDED".equals(rejection.getError().code())) {
                    throw receiptVoidedConflict();
                }
                if (rejection.getHttpStatus() == 422
                        && "STOCK_CHANGE_KEY_MISMATCH".equals(rejection.getError().code())) {
                    checkConflictingReceipt(client, firstRequest);
                    throw rejection;
                }
                if (isConfirmedReceiptRejection(rejection)) {
                    throw rejection;
                }
                throw new StockChangeUnavailableException("Inventory 입고 결과를 확인할 수 없습니다.", rejection);
            }
        } finally {
            activeReceiptOrders.remove(poNumber);
        }
    }

    private PurchaseOrderDetailResponse applyPreparedReceipt(
            InventoryStockChangeClient client,
            PreparedReceipt prepared,
            InventoryStockChangeRequest firstRequest
    ) {
        if (prepared.alreadyPending()) {
            InventoryStockChangeResultResponse previous =
                    client.findResult(firstRequest.orderNo(), firstRequest.changeType());
            requireReceiptNotVoided(previous);
            if (previous.status() == Status.APPLIED) {
                return finishRecoveredReceipt(client, prepared.requestJson(), firstRequest, previous.result());
            }
        }

        // 토큰을 먼저 받고, Inventory에 보내기 직전에 최초 요청을 커밋한다.
        Supplier<InventoryStockChangeResponse> change = client.prepareChange(prepared.requestJson());
        if (prepared.alreadyPending()) {
            startReceiptRetry(firstRequest);
        } else {
            startReceipt(firstRequest.orderNo(), prepared.requestJson());
        }

        InventoryStockChangeResponse result;
        try {
            result = change.get();
        } catch (StockChangeRejectedException rejection) {
            if (isConfirmedReceiptRejection(rejection)) {
                if (prepared.alreadyPending()) {
                    // 재전송 거절로는 먼저 보낸 요청까지 끝났는지 확인할 수 없다.
                    recordUnresolvedReceiptRetry(firstRequest);
                } else {
                    discardRejectedReceipt(firstRequest);
                }
            }
            throw rejection;
        } catch (StockChangeUnavailableException failure) {
            InventoryStockChangeResultResponse lookup;
            try {
                lookup = client.findResult(firstRequest.orderNo(), firstRequest.changeType());
            } catch (StockChangeUnavailableException lookupFailure) {
                if (prepared.alreadyPending()) {
                    recordUnresolvedReceiptRetry(firstRequest);
                }
                throw lookupFailure;
            }
            requireReceiptNotVoided(lookup);
            if (lookup.status() == Status.APPLIED) {
                return finishRecoveredReceipt(client, prepared.requestJson(), firstRequest, lookup.result());
            }
            if (prepared.alreadyPending()) {
                recordUnresolvedReceiptRetry(firstRequest);
            }
            throw failure;
        }

        return finishReceipt(firstRequest, result);
    }

    private static void requireReceiptNotVoided(InventoryStockChangeResultResponse result) {
        if (result.status() == Status.VOIDED) {
            throw receiptVoidedConflict();
        }
    }

    private static PurchaseOrderStatusConflictException receiptVoidedConflict() {
        return new PurchaseOrderStatusConflictException("입고 미반영이 확정되어 같은 주문의 입고를 다시 실행할 수 없습니다.");
    }

    private PurchaseOrderDetailResponse finishRecoveredReceipt(
            InventoryStockChangeClient client,
            String requestJson,
            InventoryStockChangeRequest firstRequest,
            InventoryStockChangeResponse result
    ) {
        validateReceiptResult(firstRequest, result);
        // 결과 조회에는 실행자가 없으므로 최초 본문 전체가 일치해야 복구를 확정한다.
        InventoryStockChangeResponse replay = client.change(requestJson);
        validateReceiptResult(firstRequest, replay);
        if (!Boolean.TRUE.equals(replay.replayed())) {
            throw new StockChangeUnavailableException("Inventory 최초 입고 처리를 확인할 수 없습니다.");
        }
        return finishReceipt(firstRequest, result);
    }

    private void checkConflictingReceipt(
            InventoryStockChangeClient client,
            InventoryStockChangeRequest firstRequest
    ) {
        // 동일한 최초 본문에 대한 422는 결과 조회 응답만으로 실행자까지 일치함을 증명할 수 없다.
        try {
            InventoryStockChangeResultResponse lookup =
                    client.findResult(firstRequest.orderNo(), firstRequest.changeType());
            log.warn("Inventory 입고 본문 충돌. 주문번호={}, 결과 조회={}", firstRequest.orderNo(), lookup.status());
        } catch (StockChangeUnavailableException exception) {
            log.warn("Inventory 입고 본문 충돌 후 결과 조회 실패. 주문번호={}", firstRequest.orderNo());
        }
    }

    private static boolean isConfirmedReceiptRejection(StockChangeRejectedException rejection) {
        String code = rejection.getError().code();
        return switch (rejection.getHttpStatus()) {
            case 400 -> switch (code) {
                case "WAREHOUSE_INACTIVE", "WAREHOUSE_TYPE_MISMATCH", "VALIDATION_ERROR" -> true;
                default -> false;
            };
            case 404 -> "WAREHOUSE_NOT_FOUND".equals(code) || "ITEM_NOT_FOUND".equals(code);
            default -> false;
        };
    }

    private void startReceipt(String poNumber, String requestJson) {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.executeWithoutResult(status -> {
            PurchaseOrder order = purchaseOrderRepository.findForUpdateByPoNumber(poNumber)
                    .orElseThrow(PurchaseOrderNotFoundException::new);
            order.startReceipt(requestJson);
        });
    }

    private void discardRejectedReceipt(InventoryStockChangeRequest firstRequest) {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.executeWithoutResult(status -> {
            PurchaseOrder order = purchaseOrderRepository.findForUpdateByPoNumber(firstRequest.orderNo())
                    .orElseThrow(PurchaseOrderNotFoundException::new);
            requireSameReceiptRequest(order, firstRequest);
            if (order.isReceiptRetryStarted()) {
                throw new StockChangeUnavailableException("다른 입고 요청의 결과를 확인할 수 없습니다.");
            }
            order.discardReceipt();
        });
    }

    private void startReceiptRetry(InventoryStockChangeRequest firstRequest) {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.executeWithoutResult(status -> {
            PurchaseOrder order = purchaseOrderRepository.findForUpdateByPoNumber(firstRequest.orderNo())
                    .orElseThrow(PurchaseOrderNotFoundException::new);
            requireSameReceiptRequest(order, firstRequest);
            requireReceiptCancellationNotPending(order);
            // 먼저 보낸 입고가 거절되더라도 이미 시작한 재시도의 진행 정보를 지우면 안 된다.
            order.markReceiptRetryStarted();
        });
    }

    private void recordUnresolvedReceiptRetry(InventoryStockChangeRequest firstRequest) {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.executeWithoutResult(status -> {
            PurchaseOrder order = purchaseOrderRepository.findForUpdateByPoNumber(firstRequest.orderNo())
                    .orElseThrow(PurchaseOrderNotFoundException::new);
            if (order.getStatus() == PurchaseOrderStatus.RECEIVED || order.getStatus() == PurchaseOrderStatus.CANCELED) {
                return;
            }
            requireSameReceiptRequest(order, firstRequest);
            order.markReceiptRetryUnresolved();
        });
    }

    private static void requireReceiptCancellationNotPending(PurchaseOrder order) {
        if (order.isReceiptCancellationPending()) {
            throw new PurchaseOrderStatusConflictException("입고 미반영 확정이 진행 중인 구매 주문입니다.");
        }
    }

    private PreparedReceipt prepareReceipt(
            String poNumber,
            PurchaseOrderReceiveRequest request,
            InventoryStockChangeRequest.Actor actor
    ) {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        return transaction.execute(status -> {
            PurchaseOrder order = purchaseOrderRepository.findForUpdateByPoNumber(poNumber)
                    .orElseThrow(PurchaseOrderNotFoundException::new);

            if (order.getStatus() != PurchaseOrderStatus.CONFIRMED) {
                throw new PurchaseOrderStatusConflictException("확정 상태의 구매 주문만 입고할 수 있습니다.");
            }
            requireReceiptCancellationNotPending(order);

            List<PurchaseOrderLine> orderLines =
                    purchaseOrderLineRepository.findAllByPoIdOrderByLineNoAsc(order.getId());
            validateReceiptRequest(request, orderLines, LocalDate.now(SEOUL_ZONE));

            if (order.getInventoryChangeType() != null) {
                String requestJson = order.getInventoryRequest();
                InventoryStockChangeRequest firstRequest =
                        jsonMapper.readValue(requestJson, InventoryStockChangeRequest.class);
                if (!request.receivedDate().equals(firstRequest.businessDate())) {
                    throw new PurchaseOrderStatusConflictException(
                            "최초 입고일(%s)과 같은 날짜를 입력해 주세요.".formatted(firstRequest.businessDate()));
                }
                return new PreparedReceipt(requestJson, true);
            }

            List<InventoryStockChangeRequest.Line> stockLines = new ArrayList<>(orderLines.size());
            for (int index = 0; index < orderLines.size(); index++) {
                PurchaseOrderLine line = orderLines.get(index);
                stockLines.add(new InventoryStockChangeRequest.Line(
                        index + 1, line.getSku(), line.getOrderedQuantity()));
            }

            InventoryStockChangeRequest stockRequest = new InventoryStockChangeRequest(
                    PurchaseOrder.RECEIPT_CHANGE_TYPE,
                    order.getPoNumber(),
                    order.getTargetWarehouseCode(),
                    null,
                    request.receivedDate(),
                    actor,
                    stockLines
            );
            return new PreparedReceipt(jsonMapper.writeValueAsString(stockRequest), false);
        });
    }

    private record PreparedReceipt(String requestJson, boolean alreadyPending) {
    }

    private PurchaseOrderDetailResponse finishReceipt(
            InventoryStockChangeRequest firstRequest,
            InventoryStockChangeResponse result
    ) {
        validateReceiptResult(firstRequest, result);

        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        return transaction.execute(status -> {
            PurchaseOrder order = purchaseOrderRepository.findForUpdateByPoNumber(firstRequest.orderNo())
                    .orElseThrow(PurchaseOrderNotFoundException::new);

            if (order.getStatus() == PurchaseOrderStatus.RECEIVED) {
                return loadOrderDetail(order);
            }

            requireSameReceiptRequest(order, firstRequest);

            List<PurchaseOrderLine> orderLines =
                    purchaseOrderLineRepository.findAllByPoIdOrderByLineNoAsc(order.getId());
            if (orderLines.size() != firstRequest.lines().size()) {
                throw new PurchaseOrderStatusConflictException("입고 요청과 주문 품목이 일치하지 않습니다.");
            }

            for (int index = 0; index < orderLines.size(); index++) {
                PurchaseOrderLine orderLine = orderLines.get(index);
                InventoryStockChangeRequest.Line requestedLine = firstRequest.lines().get(index);
                if (!requestedLine.sku().equals(orderLine.getSku())
                        || requestedLine.quantity() != orderLine.getOrderedQuantity()) {
                    throw new PurchaseOrderStatusConflictException("입고 요청과 주문 품목이 일치하지 않습니다.");
                }
                orderLine.receiveAll();
            }

            LocalDateTime processedAt = result.processedAt().atZoneSameInstant(SEOUL_ZONE).toLocalDateTime();
            Actor actor = firstRequest.actor();
            order.completeReceipt(actor.employeeNumber(), actor.name(), firstRequest.businessDate(), processedAt);
            return loadOrderDetail(order);
        });
    }

    private void requireSameReceiptRequest(PurchaseOrder order, InventoryStockChangeRequest firstRequest) {
        String pendingRequestJson = order.getInventoryRequest();
        if (order.getStatus() != PurchaseOrderStatus.CONFIRMED
                || !PurchaseOrder.RECEIPT_CHANGE_TYPE.equals(order.getInventoryChangeType())
                || pendingRequestJson == null
                || !firstRequest.equals(jsonMapper.readValue(pendingRequestJson, InventoryStockChangeRequest.class))) {
            throw new PurchaseOrderStatusConflictException("입고 진행 정보가 변경되었습니다.");
        }
    }

    private static void validateReceiptResult(
            InventoryStockChangeRequest firstRequest,
            InventoryStockChangeResponse result
    ) {
        if (result == null
                || !firstRequest.changeType().equals(result.changeType())
                || !firstRequest.orderNo().equals(result.orderNo())
                || !firstRequest.warehouseCode().equals(result.warehouseCode())
                || !Objects.equals(firstRequest.destinationWarehouseCode(), result.destinationWarehouseCode())
                || !firstRequest.businessDate().equals(result.businessDate())
                || result.processedAt() == null
                || result.lines() == null
                || firstRequest.lines().size() != result.lines().size()) {
            throw new StockChangeUnavailableException("Inventory 입고 결과가 최초 요청과 일치하지 않습니다.");
        }

        for (int index = 0; index < firstRequest.lines().size(); index++) {
            InventoryStockChangeRequest.Line requested = firstRequest.lines().get(index);
            InventoryStockChangeResponse.LineResult applied = result.lines().get(index);
            if (applied == null
                    || requested.lineNo() != applied.lineNo()
                    || !requested.sku().equals(applied.sku())
                    || requested.quantity() != applied.quantity()) {
                throw new StockChangeUnavailableException("Inventory 입고 품목이 최초 요청과 일치하지 않습니다.");
            }
        }
    }

    private static void validateReceiptRequest(
            PurchaseOrderReceiveRequest request,
            List<PurchaseOrderLine> orderLines,
            LocalDate today
    ) {
        LocalDate receivedDate = request.receivedDate();
        if (receivedDate == null || receivedDate.isAfter(today)) {
            throw new InvalidPurchaseOrderInputException(
                    "receivedDate", "실제 입고일은 오늘 또는 이전 날짜로 입력해 주세요.");
        }

        List<PurchaseOrderReceiveRequest.Line> receivedLines = request.lines();
        if (receivedLines == null || receivedLines.isEmpty() || orderLines.isEmpty()) {
            throw new InvalidPurchaseOrderInputException("lines", "입고할 주문 품목을 모두 입력해 주세요.");
        }

        Map<Integer, Integer> orderedQuantitiesByLineNo = new HashMap<>();
        for (PurchaseOrderLine orderLine : orderLines) {
            orderedQuantitiesByLineNo.put(orderLine.getLineNo(), orderLine.getOrderedQuantity());
        }

        Set<Integer> receivedLineNumbers = new HashSet<>();
        for (int index = 0; index < receivedLines.size(); index++) {
            PurchaseOrderReceiveRequest.Line receivedLine = receivedLines.get(index);
            String field = "lines[" + index + "]";
            Integer lineNo = receivedLine.lineNo();

            Integer orderedQuantity = orderedQuantitiesByLineNo.get(lineNo);
            if (orderedQuantity == null) {
                throw new InvalidPurchaseOrderInputException(field + ".lineNo", "주문에 없는 품목 줄입니다.");
            }
            if (!receivedLineNumbers.add(lineNo)) {
                throw new InvalidPurchaseOrderInputException(field + ".lineNo", "같은 품목 줄을 두 번 입력할 수 없습니다.");
            }
            if (!orderedQuantity.equals(receivedLine.receivedQuantity())) {
                throw new InvalidPurchaseOrderInputException(
                        field + ".receivedQuantity", "실입고 수량은 주문 수량과 같아야 합니다.");
            }
        }

        if (receivedLineNumbers.size() != orderedQuantitiesByLineNo.size()) {
            throw new InvalidPurchaseOrderInputException("lines", "입고할 주문 품목을 모두 입력해 주세요.");
        }
    }

    private record ConfirmationSnapshot(long version, String targetWarehouseCode, List<String> skus) {
    }

    private DraftSnapshot readDraftSnapshot(String poNumber, long version, boolean updatesLines) {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setReadOnly(true);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        return transaction.execute(status -> {
            PurchaseOrder order = purchaseOrderRepository.findByPoNumber(poNumber)
                    .orElseThrow(PurchaseOrderNotFoundException::new);
            requireEditableVersion(order, version);

            Set<String> savedSkus = new HashSet<>();
            if (updatesLines) {
                for (PurchaseOrderLine line : purchaseOrderLineRepository.findAllByPoIdOrderByLineNoAsc(order.getId())) {
                    savedSkus.add(line.getSku());
                }
            }
            return new DraftSnapshot(order.getTargetWarehouseCode(), savedSkus);
        });
    }

    private static void requireEditableVersion(PurchaseOrder order, long version) {
        if (order.getStatus() != PurchaseOrderStatus.DRAFT) {
            throw new PurchaseOrderStatusConflictException();
        }
        if (order.getVersion() != version) {
            throw new PurchaseOrderVersionConflictException();
        }
    }

    private record DraftSnapshot(String targetWarehouseCode, Set<String> savedSkus) {
    }

    public PurchaseOrderDetailResponse cancelPurchaseOrder(String poNumber) {
        if (!activeReceiptOrders.add(poNumber)) {
            throw new PurchaseOrderStatusConflictException("입고 또는 미반영 확정이 진행 중인 구매 주문입니다.");
        }

        try {
            PreparedCancellation prepared = prepareCancellation(poNumber);
            if (prepared.canceledOrder() != null) {
                return prepared.canceledOrder();
            }

            InventoryStockChangeClient client = requireStockChangeClient();
            InventoryStockChangeRequest firstRequest = prepared.firstRequest();
            InventoryStockChangeResultResponse result = client.findResult(poNumber, firstRequest.changeType());
            if (result.status() == Status.NOT_APPLIED) {
                result = client.voidChange(poNumber, firstRequest.changeType());
            }
            if (result.status() == Status.APPLIED) {
                try {
                    finishRecoveredReceipt(client, prepared.requestJson(), firstRequest, result.result());
                } catch (StockChangeRejectedException rejection) {
                    throw new StockChangeUnavailableException("Inventory 최초 입고 처리를 확인할 수 없습니다.", rejection);
                }
                throw new PurchaseOrderStatusConflictException("이미 입고된 구매 주문은 취소할 수 없습니다.");
            }

            return finishVoidedCancellation(firstRequest);
        } finally {
            activeReceiptOrders.remove(poNumber);
        }
    }

    private PreparedCancellation prepareCancellation(String poNumber) {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        return transaction.execute(status -> {
            PurchaseOrder order = purchaseOrderRepository.findForUpdateByPoNumber(poNumber)
                    .orElseThrow(PurchaseOrderNotFoundException::new);
            if (order.getInventoryChangeType() == null) {
                order.cancel();
                return new PreparedCancellation(loadOrderDetail(order), null, null);
            }

            requireStockChangeClient();
            String requestJson = order.getInventoryRequest();
            InventoryStockChangeRequest firstRequest = jsonMapper.readValue(requestJson, InventoryStockChangeRequest.class);
            if (!poNumber.equals(firstRequest.orderNo())
                    || !PurchaseOrder.RECEIPT_CHANGE_TYPE.equals(firstRequest.changeType())) {
                throw new PurchaseOrderStatusConflictException("입고 진행 정보가 구매 주문과 일치하지 않습니다.");
            }
            // 차단 요청이 늦게 도착해도 새 입고가 시작되지 않도록 발송 전에 저장한다.
            order.startReceiptCancellation();
            return new PreparedCancellation(null, requestJson, firstRequest);
        });
    }

    private PurchaseOrderDetailResponse finishVoidedCancellation(InventoryStockChangeRequest firstRequest) {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        return transaction.execute(status -> {
            PurchaseOrder order = purchaseOrderRepository.findForUpdateByPoNumber(firstRequest.orderNo())
                    .orElseThrow(PurchaseOrderNotFoundException::new);
            if (order.getStatus() != PurchaseOrderStatus.CANCELED) {
                requireSameReceiptRequest(order, firstRequest);
                order.cancelVoidedReceipt();
            }
            return loadOrderDetail(order);
        });
    }

    private record PreparedCancellation(
            PurchaseOrderDetailResponse canceledOrder,
            String requestJson,
            InventoryStockChangeRequest firstRequest
    ) {
    }

    private InventoryStockChangeClient requireStockChangeClient() {
        return inventoryStockChangeClient.orElseThrow(
                () -> new StockChangeUnavailableException("Inventory 입고 연동 설정을 확인해 주세요."));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PurchaseOrderDetailResponse getPurchaseOrder(String poNumber) {
        PurchaseOrder order = purchaseOrderRepository.findByPoNumber(poNumber)
                .orElseThrow(PurchaseOrderNotFoundException::new);
        return loadOrderDetail(order);
    }

    private PurchaseOrderDetailResponse loadOrderDetail(PurchaseOrder order) {
        Vendor vendor = vendorRepository.findById(order.getVendorId())
                .orElseThrow(() -> new IllegalStateException("구매 주문에 연결된 공급사를 찾을 수 없습니다."));

        List<PurchaseOrderLine> orderLines =
                purchaseOrderLineRepository.findAllByPoIdOrderByLineNoAsc(order.getId());

        return toDetailResponse(order, vendor, orderLines);
    }

    private static PurchaseOrderDetailResponse toDetailResponse(
            PurchaseOrder order,
            Vendor vendor,
            List<PurchaseOrderLine> orderLines
    ) {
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
                order.getVersion(),
                order.getExpectedArrivalDate(),
                order.getNote(),
                order.getCreatedBy(),
                order.getCreatedByNameSnapshot(),
                order.getCreatedAt(),
                order.getConfirmedBy(),
                order.getConfirmedByNameSnapshot(),
                order.getConfirmedDate(),
                order.getConfirmedAt(),
                order.getReceivedBy(),
                order.getReceivedByNameSnapshot(),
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
            startDate = endDate.minusDays(DEFAULT_LIST_PERIOD_DAYS - 1);
            if (startDate.isBefore(MIN_LIST_DATE)) {
                startDate = MIN_LIST_DATE;
            }
        }

        String dateRangeField = request.endDate() == null ? "startDate" : "endDate";
        if (startDate.isAfter(endDate)) {
            throw new InvalidPurchaseOrderDateRangeException(dateRangeField, "시작일은 종료일보다 늦을 수 없습니다.");
        }
        if (ChronoUnit.DAYS.between(startDate, endDate) + 1 > MAX_LIST_PERIOD_DAYS) {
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
                startInclusive, endExclusive, statuses, vendorCode, keyword, request.delayed(), today);
        int totalPages = Math.toIntExact(totalCount / pageSize + (totalCount % pageSize == 0 ? 0 : 1));

        if (offset >= totalCount) {
            return new PageResponse<>(List.of(), totalCount, totalPages);
        }

        List<PurchaseOrderListRow> rows = purchaseOrderRepository.findListRows(
                startInclusive, endExclusive, statuses, vendorCode, keyword, request.delayed(), today,
                request.sort(), request.direction(), pageSize, offset);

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
        LocalDateTime startInclusive = today.minusDays(DEFAULT_LIST_PERIOD_DAYS - 1).atStartOfDay();
        LocalDateTime endExclusive = today.plusDays(1).atStartOfDay();

        return purchaseOrderRepository.findSummary(startInclusive, endExclusive, today);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PurchaseOrderDashboardResponse getPurchaseOrderDashboard() {
        LocalDate today = LocalDate.now(SEOUL_ZONE);
        DashboardCounts counts = purchaseOrderRepository.findDashboardCounts(today, today.plusDays(7));

        List<DelayedOrder> delayedOrders = new ArrayList<>();
        for (DelayedDashboardOrderRow row : purchaseOrderRepository.findDelayedDashboardOrders(today)) {
            LocalDate expectedArrivalDate = row.getExpectedArrivalDate();
            delayedOrders.add(new DelayedOrder(
                    row.getPoNumber(),
                    "PO",
                    row.getTargetWarehouseCode(),
                    expectedArrivalDate,
                    formatDashboardItemSummary(row.getFirstItemName(), row.getLineCount()),
                    ChronoUnit.DAYS.between(expectedArrivalDate, today)
            ));
        }

        return new PurchaseOrderDashboardResponse(
                counts.getConfirmedCount(),
                counts.getDueWithin7DaysCount(),
                counts.getDelayedCount(),
                List.copyOf(delayedOrders)
        );
    }

    private static String formatDashboardItemSummary(String firstItemName, long lineCount) {
        if (lineCount == 0) {
            return "품목 없음";
        }
        if (lineCount == 1) {
            return firstItemName;
        }
        return firstItemName + " 외 " + (lineCount - 1) + "건";
    }

    private List<PurchaseOrderLine> applyDraftLines(
            Long poId,
            List<PurchaseOrderCreateRequest.Line> requestedLines,
            List<PurchaseOrderLine> existingLines,
            Map<String, PurchaseOrderLine> existingBySku,
            Map<String, LookupItem> newItemsBySku
    ) {
        Set<String> requestedSkus = new HashSet<>();
        List<PurchaseOrderLine> resultLines = new ArrayList<>();
        List<PurchaseOrderLine> addedLines = new ArrayList<>();
        int lastLineNo = existingLines.isEmpty() ? 0 : existingLines.get(existingLines.size() - 1).getLineNo();

        for (PurchaseOrderCreateRequest.Line requested : requestedLines) {
            String sku = requested.sku();
            requestedSkus.add(sku);
            PurchaseOrderLine line = existingBySku.get(sku);
            if (line == null) {
                line = newOrderLine(poId, ++lastLineNo, requested, newItemsBySku.get(sku));
                addedLines.add(line);
            } else {
                line.updateOrderedQuantity(requested.orderedQuantity());
            }
            resultLines.add(line);
        }

        List<PurchaseOrderLine> removedLines = existingLines.stream()
                .filter(line -> !requestedSkus.contains(line.getSku()))
                .toList();
        purchaseOrderLineRepository.deleteAll(removedLines);
        purchaseOrderLineRepository.saveAll(addedLines);

        resultLines.sort(Comparator.comparingInt(PurchaseOrderLine::getLineNo));
        return resultLines;
    }

    private static PurchaseOrderLine newOrderLine(
            Long poId, int lineNo, PurchaseOrderCreateRequest.Line line, LookupItem item
    ) {
        return PurchaseOrderLine.builder()
                .poId(poId)
                .lineNo(lineNo)
                .sku(line.sku())
                .nameSnapshot(item.name())
                .unitSnapshot(item.unit())
                .unitPriceSnapshot(BigDecimal.valueOf(item.unitPrice()))
                .orderedQuantity(line.orderedQuantity())
                .build();
    }

    private static String requireUpdateCode(String value, String field, String message) {
        if (value == null || value.isBlank()) {
            throw new InvalidPurchaseOrderInputException(field, message);
        }
        return value;
    }

    private static List<PurchaseOrderCreateRequest.Line> normalizeDraftLines(
            List<PurchaseOrderCreateRequest.Line> lines
    ) {
        if (lines == null) {
            return List.of();
        }

        List<PurchaseOrderCreateRequest.Line> normalizedLines = new ArrayList<>(lines.size());
        Set<String> seenSkus = new HashSet<>();

        for (int index = 0; index < lines.size(); index++) {
            PurchaseOrderCreateRequest.Line line = lines.get(index);
            String sku = line.sku().strip().toUpperCase(Locale.ROOT);
            String field = "lines[" + index + "].sku";

            if (!SKU_PATTERN.matcher(sku).matches()) {
                throw new InvalidPurchaseOrderInputException(
                        field, "부품 코드는 영문 대문자, 숫자, 하이픈으로 1~50자여야 합니다.");
            }
            if (!seenSkus.add(sku)) {
                throw new InvalidPurchaseOrderInputException(
                        field, "같은 부품은 주문에 한 번만 추가할 수 있습니다.");
            }

            normalizedLines.add(new PurchaseOrderCreateRequest.Line(sku, line.orderedQuantity()));
        }
        return normalizedLines;
    }

    private Map<String, LookupItem> lookupDraftItems(
            List<PurchaseOrderCreateRequest.Line> lines, Set<String> alreadySavedSkus
    ) {
        List<String> skus = lines.stream()
                .map(PurchaseOrderCreateRequest.Line::sku)
                .filter(sku -> !alreadySavedSkus.contains(sku))
                .toList();

        Map<String, LookupItem> itemsBySku = lookupItemsBySku(skus);
        if (itemsBySku.values().stream().anyMatch(item -> !hasValidSnapshot(item))) {
            throw new ItemLookupUnavailableException("Item의 부품 응답이 올바르지 않습니다.");
        }

        for (int index = 0; index < lines.size(); index++) {
            String sku = lines.get(index).sku();
            if (!alreadySavedSkus.contains(sku)) {
                requireActiveItem(itemsBySku.get(sku), index);
            }
        }

        return itemsBySku;
    }

    private void validateConfirmationItems(List<String> skus) {
        Map<String, LookupItem> itemsBySku = lookupItemsBySku(skus);
        for (int index = 0; index < skus.size(); index++) {
            requireActiveItem(itemsBySku.get(skus.get(index)), index);
        }
    }

    private Map<String, LookupItem> lookupItemsBySku(List<String> skus) {
        if (skus.isEmpty()) {
            return Map.of();
        }

        ItemLookupClient client = itemLookupClient.orElseThrow(
                () -> new ItemLookupUnavailableException("Item 부품 조회를 사용할 수 없습니다."));
        ItemLookupResponse result = client.lookup(skus);

        Map<String, LookupItem> itemsBySku = new HashMap<>();
        Set<String> unaccountedSkus = new HashSet<>(skus);

        for (LookupItem item : result.items()) {
            if (item == null || item.active() == null || !unaccountedSkus.remove(item.sku())) {
                throw new ItemLookupUnavailableException("Item의 부품 응답이 올바르지 않습니다.");
            }
            itemsBySku.put(item.sku(), item);
        }

        for (String missingSku : result.missingSkus()) {
            if (!unaccountedSkus.remove(missingSku)) {
                throw new ItemLookupUnavailableException("Item의 누락 SKU 응답이 올바르지 않습니다.");
            }
        }

        if (!unaccountedSkus.isEmpty()) {
            throw new ItemLookupUnavailableException("Item 응답에 요청한 부품 정보가 빠져 있습니다.");
        }

        return itemsBySku;
    }

    private static void requireActiveItem(LookupItem item, int index) {
        String field = "lines[" + index + "].sku";
        if (item == null) {
            throw new InvalidPurchaseOrderInputException(field, "존재하지 않는 부품 코드입니다.");
        }
        if (!item.active()) {
            throw new InvalidPurchaseOrderInputException(field, "활성 부품만 주문할 수 있습니다.");
        }
    }

    private static boolean hasValidSnapshot(LookupItem item) {
        return item != null
                && item.name() != null && !item.name().isBlank() && item.name().length() <= 200
                && item.unit() != null && !item.unit().isBlank() && item.unit().length() <= 8
                && item.unitPrice() != null && item.unitPrice() >= 0
                && item.active() != null;
    }

    private String generatePurchaseOrderNumber(LocalDateTime createdAt) {
        long sequence = purchaseOrderRepository.nextPurchaseOrderSequence();
        return String.format(Locale.ROOT, "PO-%04d-%04d", createdAt.getYear(), sequence);
    }

    private Vendor findActiveVendor(String vendorCode) {
        return vendorRepository.findForUpdateByVendorCode(vendorCode)
                .filter(Vendor::isActive)
                .orElseThrow(PurchaseOrderService::invalidVendorCode);
    }

    private Vendor findActiveVendorById(Long vendorId) {
        return vendorRepository.findForUpdateById(vendorId)
                .filter(Vendor::isActive)
                .orElseThrow(PurchaseOrderService::invalidVendorCode);
    }

    private static InvalidPurchaseOrderInputException invalidVendorCode() {
        return new InvalidPurchaseOrderInputException("vendorCode", "활성 공급사를 선택해 주세요.");
    }

    private String requireActiveHqWarehouse(String warehouseCode) {
        InventoryWarehouseClient client = inventoryWarehouseClient.orElseThrow(
                () -> new WarehouseLookupUnavailableException("Inventory 창고 조회를 사용할 수 없습니다."));

        return client.findByCode(warehouseCode)
                .filter(warehouse -> "HQ".equals(warehouse.type())
                        && Boolean.TRUE.equals(warehouse.active()))
                .map(InventoryWarehouseResponse::code)
                .orElseThrow(() -> new InvalidPurchaseOrderInputException(
                        "targetWarehouseCode", "활성 본사 납품 창고를 선택해 주세요."));
    }

    private static void validateDraftExpectedArrivalDate(LocalDate expectedArrivalDate, LocalDate today) {
        if (expectedArrivalDate == null) {
            return;
        }

        LocalDate latestArrivalDate = today.plusYears(1);

        if (expectedArrivalDate.isBefore(today)
                || expectedArrivalDate.isAfter(latestArrivalDate)) {
            throw new InvalidPurchaseOrderInputException(
                    "expectedArrivalDate",
                    "도착 예정일은 오늘부터 1년 뒤까지 입력할 수 있습니다.");
        }
    }

    private static void validateListDate(String field, LocalDate date) {
        if (date != null && (date.isBefore(MIN_LIST_DATE) || date.isAfter(MAX_LIST_DATE))) {
            throw new InvalidPurchaseOrderDateRangeException(
                    field, "조회 날짜는 0001-01-01부터 9999-12-31까지 입력할 수 있습니다.");
        }
    }
}
