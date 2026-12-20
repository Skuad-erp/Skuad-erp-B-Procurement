package com.skuad.procurement.service;

import com.skuad.procurement.client.inventory.InventoryStockChangeClient;
import com.skuad.procurement.client.inventory.InventoryStockChangeClient.StockChangeUnavailableException;
import com.skuad.procurement.client.inventory.InventoryStockChangeRequest;
import com.skuad.procurement.client.inventory.InventoryStockChangeResponse;
import com.skuad.procurement.client.inventory.InventoryStockChangeResultResponse;
import com.skuad.procurement.client.inventory.InventoryStockChangeResultResponse.Status;
import com.skuad.procurement.client.inventory.InventoryWarehouseClient;
import com.skuad.procurement.client.inventory.InventoryWarehouseResponse;
import com.skuad.procurement.client.item.ItemLookupClient;
import com.skuad.procurement.client.item.ItemLookupResponse;
import com.skuad.procurement.dto.PurchaseOrderCreateRequest;
import com.skuad.procurement.dto.PurchaseOrderCreateResponse;
import com.skuad.procurement.dto.PurchaseOrderDetailResponse;
import com.skuad.procurement.dto.PurchaseOrderReceiveRequest;
import com.skuad.procurement.entity.PurchaseOrder;
import com.skuad.procurement.entity.PurchaseOrderLine;
import com.skuad.procurement.entity.PurchaseOrderStatus;
import com.skuad.procurement.entity.Vendor;
import com.skuad.procurement.exception.InvalidPurchaseOrderInputException;
import com.skuad.procurement.exception.PurchaseOrderStatusConflictException;
import com.skuad.procurement.repository.PurchaseOrderLineRepository;
import com.skuad.procurement.repository.PurchaseOrderRepository;
import com.skuad.procurement.repository.VendorRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static com.skuad.procurement.entity.PurchaseOrderStatus.CANCELED;
import static com.skuad.procurement.entity.PurchaseOrderStatus.CONFIRMED;
import static com.skuad.procurement.entity.PurchaseOrderStatus.DRAFT;
import static com.skuad.procurement.entity.PurchaseOrderStatus.RECEIVED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PurchaseOrderServiceTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final long ORDER_ID = 4L;
    private static final long VENDOR_ID = 3L;
    private static final String PO_NUMBER = "PO-2026-0004";
    private static final String WAREHOUSE_CODE = "WH-HQ-001";
    private static final String SKU = "RLY-12V-30A-01";
    private static final int ORDERED_QUANTITY = 100;
    private static final InventoryStockChangeRequest.Actor ACTOR =
            new InventoryStockChangeRequest.Actor("HQ001", "김영희");

    @Mock private PurchaseOrderRepository orders;
    @Mock private PurchaseOrderLineRepository lines;
    @Mock private VendorRepository vendors;
    @Mock private InventoryWarehouseClient warehouses;
    @Mock private InventoryStockChangeClient stockChanges;
    @Mock private ItemLookupClient items;
    @Mock private PlatformTransactionManager transactions;

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private PurchaseOrderService service;
    private Vendor vendor;
    private LocalDate today;

    @BeforeEach
    void setUp() {
        today = LocalDate.now(SEOUL);
        vendor = Vendor.builder().vendorCode("VD-003").name("한라엔진부품").build();
        ReflectionTestUtils.setField(vendor, "id", VENDOR_ID);
        // Status changes use TransactionTemplate, while the detail read is a direct unit call.
        lenient().when(transactions.getTransaction(any(TransactionDefinition.class)))
                .thenAnswer(invocation -> new SimpleTransactionStatus());
        service = new PurchaseOrderService(orders, lines, vendors, Optional.of(warehouses),
                Optional.of(stockChanges), Optional.of(items), transactions, jsonMapper);
    }

    @Test
    void storesCreatorNameAndReadsItFromOrderDetail() {
        PurchaseOrderCreateRequest request = new PurchaseOrderCreateRequest(
                vendor.getVendorCode(), WAREHOUSE_CODE, null, null, List.of());
        when(warehouses.findByCode(WAREHOUSE_CODE))
                .thenReturn(Optional.of(new InventoryWarehouseResponse(WAREHOUSE_CODE, "HQ", true)));
        when(vendors.findForUpdateByVendorCode(vendor.getVendorCode())).thenReturn(Optional.of(vendor));
        when(orders.nextPurchaseOrderSequence()).thenReturn(ORDER_ID);
        when(orders.save(any(PurchaseOrder.class))).thenAnswer(invocation -> {
            PurchaseOrder order = invocation.getArgument(0);
            ReflectionTestUtils.setField(order, "id", ORDER_ID);
            return order;
        });

        PurchaseOrderCreateResponse created = service.createDraft(request, ACTOR.employeeNumber(), ACTOR.name());

        ArgumentCaptor<PurchaseOrder> savedOrder = ArgumentCaptor.forClass(PurchaseOrder.class);
        verify(orders).save(savedOrder.capture());
        when(orders.findByPoNumber(created.poNumber())).thenReturn(Optional.of(savedOrder.getValue()));
        when(vendors.findById(VENDOR_ID)).thenReturn(Optional.of(vendor));
        PurchaseOrderDetailResponse detail = service.getPurchaseOrder(created.poNumber());

        assertEquals(ACTOR.employeeNumber(), detail.createdBy());
        assertEquals(ACTOR.name(), detail.createdByName());
    }

    @Test
    void confirmsValidDraftWithoutChangingStock() {
        PurchaseOrder order = draft(today.plusDays(1));
        PurchaseOrderLine line = orderLine();
        when(orders.findByPoNumber(PO_NUMBER)).thenReturn(Optional.of(order));
        when(orders.findForUpdateByPoNumber(PO_NUMBER)).thenReturn(Optional.of(order));
        when(lines.findAllByPoIdOrderByLineNoAsc(ORDER_ID)).thenReturn(List.of(line));
        when(vendors.findForUpdateById(VENDOR_ID)).thenReturn(Optional.of(vendor));
        stubConfirmationLookups(true);

        PurchaseOrderDetailResponse response = service.confirmDraft(PO_NUMBER, ACTOR.employeeNumber(), ACTOR.name());

        assertEquals(CONFIRMED, response.status());
        assertEquals(CONFIRMED, order.getStatus());
        assertEquals(ACTOR.employeeNumber(), response.confirmedBy());
        assertEquals(ACTOR.name(), response.confirmedByName());
        assertNotNull(response.confirmedAt());
        assertEquals(0, line.getReceivedQuantity());
        verifyNoInteractions(stockChanges);
    }

    @Test
    void keepsDraftWhenArrivalDateIsMissing() {
        PurchaseOrder order = draft(null);
        when(orders.findByPoNumber(PO_NUMBER)).thenReturn(Optional.of(order));

        InvalidPurchaseOrderInputException failure = assertThrows(InvalidPurchaseOrderInputException.class,
                () -> service.confirmDraft(PO_NUMBER, ACTOR.employeeNumber(), ACTOR.name()));

        assertEquals("expectedArrivalDate", failure.getField());
        assertEquals(DRAFT, order.getStatus());
        assertNull(order.getConfirmedAt());
        assertNull(order.getConfirmedByNameSnapshot());
        verifyNoInteractions(stockChanges);
    }

    @Test
    void keepsDraftWhenItemWasDeactivatedBeforeConfirmation() {
        PurchaseOrder order = draft(today.plusDays(1));
        when(orders.findByPoNumber(PO_NUMBER)).thenReturn(Optional.of(order));
        when(lines.findAllByPoIdOrderByLineNoAsc(ORDER_ID)).thenReturn(List.of(orderLine()));
        stubConfirmationLookups(false);

        InvalidPurchaseOrderInputException failure = assertThrows(InvalidPurchaseOrderInputException.class,
                () -> service.confirmDraft(PO_NUMBER, ACTOR.employeeNumber(), ACTOR.name()));

        assertEquals("lines[0].sku", failure.getField());
        assertEquals(DRAFT, order.getStatus());
        assertNull(order.getConfirmedAt());
        verifyNoInteractions(stockChanges);
    }

    @Test
    void receivesAllOrderedUnitsAndRejectsAnotherReceipt() {
        PurchaseOrder order = confirmedOrder();
        PurchaseOrderLine line = orderLine();
        LocalDate receivedDate = today.minusDays(1);
        OffsetDateTime processedAt = today.atTime(10, 0).atZone(SEOUL).toOffsetDateTime();
        when(orders.findForUpdateByPoNumber(PO_NUMBER)).thenReturn(Optional.of(order));
        when(lines.findAllByPoIdOrderByLineNoAsc(ORDER_ID)).thenReturn(List.of(line));
        when(vendors.findById(VENDOR_ID)).thenReturn(Optional.of(vendor));
        when(stockChanges.prepareChange(anyString())).thenReturn(() -> new InventoryStockChangeResponse(
                PurchaseOrder.RECEIPT_CHANGE_TYPE, PO_NUMBER, WAREHOUSE_CODE, null, receivedDate,
                processedAt, false, List.of(new InventoryStockChangeResponse.LineResult(1, SKU, ORDERED_QUANTITY, 100))));

        PurchaseOrderReceiveRequest request = receipt(receivedDate, ORDERED_QUANTITY);
        PurchaseOrderDetailResponse response = service.receivePurchaseOrder(PO_NUMBER, request, ACTOR);

        assertEquals(RECEIVED, response.status());
        assertEquals(RECEIVED, order.getStatus());
        assertEquals(ACTOR.employeeNumber(), response.receivedBy());
        assertEquals(ACTOR.name(), response.receivedByName());
        assertEquals(receivedDate, response.receivedDate());
        assertEquals(processedAt.toLocalDateTime(), response.receivedAt());
        assertEquals(ORDERED_QUANTITY, line.getReceivedQuantity());
        assertNull(order.getInventoryChangeType());
        assertNull(order.getInventoryRequest());
        assertThrows(PurchaseOrderStatusConflictException.class,
                () -> service.receivePurchaseOrder(PO_NUMBER, request, ACTOR));

        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(stockChanges).prepareChange(body.capture());
        InventoryStockChangeRequest expected = new InventoryStockChangeRequest(
                PurchaseOrder.RECEIPT_CHANGE_TYPE, PO_NUMBER, WAREHOUSE_CODE, null, receivedDate, ACTOR,
                List.of(new InventoryStockChangeRequest.Line(1, SKU, ORDERED_QUANTITY)));
        assertEquals(expected, jsonMapper.readValue(body.getValue(), InventoryStockChangeRequest.class));
    }

    @Test
    void recoversReceiptWithTheFirstActorWhenAnotherUserRetries() {
        PurchaseOrder order = confirmedOrder();
        when(orders.findForUpdateByPoNumber(PO_NUMBER)).thenReturn(Optional.of(order));
        when(lines.findAllByPoIdOrderByLineNoAsc(ORDER_ID)).thenReturn(List.of(orderLine()));
        when(vendors.findById(VENDOR_ID)).thenReturn(Optional.of(vendor));

        LocalDate receivedDate = today;
        OffsetDateTime processedAt = receivedDate.atTime(10, 0).atZone(SEOUL).toOffsetDateTime();
        InventoryStockChangeResponse result = new InventoryStockChangeResponse(
                PurchaseOrder.RECEIPT_CHANGE_TYPE, PO_NUMBER, WAREHOUSE_CODE, null, receivedDate,
                processedAt, true, List.of(new InventoryStockChangeResponse.LineResult(1, SKU, ORDERED_QUANTITY, 100)));
        when(stockChanges.prepareChange(anyString())).thenReturn(() -> {
            throw new StockChangeUnavailableException("Inventory 입고 응답 유실");
        });
        when(stockChanges.findResult(PO_NUMBER, PurchaseOrder.RECEIPT_CHANGE_TYPE)).thenReturn(
                new InventoryStockChangeResultResponse(Status.NOT_APPLIED, null),
                new InventoryStockChangeResultResponse(Status.APPLIED, result));
        when(stockChanges.change(anyString())).thenReturn(result);

        PurchaseOrderReceiveRequest request = receipt(receivedDate, ORDERED_QUANTITY);
        assertThrows(StockChangeUnavailableException.class,
                () -> service.receivePurchaseOrder(PO_NUMBER, request, ACTOR));
        String savedRequest = order.getInventoryRequest();
        assertNotNull(savedRequest);

        InventoryStockChangeRequest.Actor retrier = new InventoryStockChangeRequest.Actor("HQ002", "신다솔");
        PurchaseOrderDetailResponse response = service.receivePurchaseOrder(PO_NUMBER, request, retrier);

        verify(stockChanges).change(savedRequest);
        assertEquals(RECEIVED, response.status());
        assertEquals(ACTOR.employeeNumber(), response.receivedBy());
        assertEquals(ACTOR.name(), response.receivedByName());
        assertNull(order.getInventoryRequest());
    }

    @Test
    void keepsEmployeeNumbersAndNullNamesForOldOrders() {
        PurchaseOrder order = confirmedOrder();
        order.startReceipt("{}");
        order.completeReceipt("HQ003", null, today, today.atTime(10, 0));
        when(orders.findByPoNumber(PO_NUMBER)).thenReturn(Optional.of(order));
        when(vendors.findById(VENDOR_ID)).thenReturn(Optional.of(vendor));

        PurchaseOrderDetailResponse detail = service.getPurchaseOrder(PO_NUMBER);

        assertEquals(ACTOR.employeeNumber(), detail.createdBy());
        assertEquals(ACTOR.employeeNumber(), detail.confirmedBy());
        assertEquals("HQ003", detail.receivedBy());
        assertNull(detail.createdByName());
        assertNull(detail.confirmedByName());
        assertNull(detail.receivedByName());
    }

    @Test
    void keepsConfirmedOrderAndDoesNotCallInventoryForPartialReceipt() {
        PurchaseOrder order = confirmedOrder();
        PurchaseOrderLine line = orderLine();
        when(orders.findForUpdateByPoNumber(PO_NUMBER)).thenReturn(Optional.of(order));
        when(lines.findAllByPoIdOrderByLineNoAsc(ORDER_ID)).thenReturn(List.of(line));

        InvalidPurchaseOrderInputException failure = assertThrows(InvalidPurchaseOrderInputException.class,
                () -> service.receivePurchaseOrder(PO_NUMBER, receipt(today, 60), ACTOR));

        assertEquals("lines[0].receivedQuantity", failure.getField());
        assertEquals(CONFIRMED, order.getStatus());
        assertEquals(0, line.getReceivedQuantity());
        assertNull(order.getInventoryRequest());
        verifyNoInteractions(stockChanges);
    }

    @ParameterizedTest
    @EnumSource(value = PurchaseOrderStatus.class, names = {"DRAFT", "CONFIRMED"})
    void cancelsDraftOrConfirmedOrderWithoutChangingStock(PurchaseOrderStatus status) {
        PurchaseOrder order = status == CONFIRMED ? confirmedOrder() : draft(null);
        when(orders.findForUpdateByPoNumber(PO_NUMBER)).thenReturn(Optional.of(order));
        when(lines.findAllByPoIdOrderByLineNoAsc(ORDER_ID)).thenReturn(List.of(orderLine()));
        when(vendors.findById(VENDOR_ID)).thenReturn(Optional.of(vendor));

        PurchaseOrderDetailResponse response = service.cancelPurchaseOrder(PO_NUMBER);

        assertEquals(CANCELED, response.status());
        assertEquals(CANCELED, order.getStatus());
        verifyNoInteractions(stockChanges);
    }

    @Test
    void rejectsCancellationAfterReceipt() {
        PurchaseOrder order = confirmedOrder();
        order.startReceipt("{}");
        order.completeReceipt(ACTOR.employeeNumber(), ACTOR.name(), today, today.atTime(10, 0));
        when(orders.findForUpdateByPoNumber(PO_NUMBER)).thenReturn(Optional.of(order));

        assertThrows(PurchaseOrderStatusConflictException.class, () -> service.cancelPurchaseOrder(PO_NUMBER));

        assertEquals(RECEIVED, order.getStatus());
        verifyNoInteractions(stockChanges);
    }

    private void stubConfirmationLookups(boolean activeItem) {
        when(warehouses.findByCode(WAREHOUSE_CODE))
                .thenReturn(Optional.of(new InventoryWarehouseResponse(WAREHOUSE_CODE, "HQ", true)));
        when(items.lookup(List.of(SKU))).thenReturn(new ItemLookupResponse(
                List.of(new ItemLookupResponse.LookupItem(SKU, "릴레이", "EA", 8500, activeItem)), List.of()));
    }

    private PurchaseOrder draft(LocalDate expectedArrivalDate) {
        PurchaseOrder order = PurchaseOrder.builder()
                .poNumber(PO_NUMBER)
                .vendor(vendor)
                .targetWarehouseCode(WAREHOUSE_CODE)
                .createdBy(ACTOR.employeeNumber())
                .createdAt(today.minusDays(1).atTime(9, 0))
                .expectedArrivalDate(expectedArrivalDate)
                .build();
        ReflectionTestUtils.setField(order, "id", ORDER_ID);
        return order;
    }

    private PurchaseOrder confirmedOrder() {
        PurchaseOrder order = draft(today);
        LocalDateTime confirmedAt = today.minusDays(1).atTime(10, 0);
        order.confirm(ACTOR.employeeNumber(), null, confirmedAt);
        return order;
    }

    private static PurchaseOrderLine orderLine() {
        return PurchaseOrderLine.builder()
                .poId(ORDER_ID)
                .lineNo(1)
                .sku(SKU)
                .nameSnapshot("릴레이")
                .unitSnapshot("EA")
                .unitPriceSnapshot(BigDecimal.valueOf(8500))
                .orderedQuantity(ORDERED_QUANTITY)
                .build();
    }

    private static PurchaseOrderReceiveRequest receipt(LocalDate receivedDate, int quantity) {
        return new PurchaseOrderReceiveRequest(receivedDate,
                List.of(new PurchaseOrderReceiveRequest.Line(1, quantity)));
    }
}
