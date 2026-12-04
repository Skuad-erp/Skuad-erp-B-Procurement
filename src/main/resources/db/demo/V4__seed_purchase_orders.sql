-- 팀 데모 CSV의 주문과 품목을 적재한다. 원본에 없는 처리 시각은 비워 둔다.
WITH seed_orders (
    po_number, vendor_code, vendor_name, warehouse_code, status,
    created_by, confirmed_by, confirmed_date, expected_arrival_date, received_date, note
) AS (
    VALUES
        ('PO-2026-0001', 'VD-001', '모비스코리아', 'WH-HQ-001', 'RECEIVED',
         'HQ002', 'HQ001', DATE '2026-04-10', DATE '2026-04-20', DATE '2026-04-19',
         '정상 입고 완료'),
        ('PO-2026-0002', 'VD-002', '만도오토', 'WH-HQ-001', 'RECEIVED',
         'HQ002', 'HQ001', DATE '2026-04-15', DATE '2026-04-25', DATE '2026-04-26',
         '입고 1일 지연'),
        ('PO-2026-0003', 'VD-003', '한라엔진부품', 'WH-HQ-001', 'CONFIRMED',
         'HQ002', 'HQ001', DATE '2026-05-10', DATE '2026-05-28', NULL,
         '입고 대기 중'),
        ('PO-2026-0004', 'VD-004', '동방전장', 'WH-HQ-001', 'CONFIRMED',
         'HQ002', 'HQ001', DATE '2026-05-22', DATE '2026-06-01', NULL,
         '릴레이 무재고 보충 발주'),
        ('PO-2026-0005', 'VD-005', '코리아타이어', 'WH-HQ-001', 'DRAFT',
         'HQ002', NULL, NULL, NULL, NULL, '작성 중'),
        ('PO-2026-0006', 'VD-003', '한라엔진부품', 'WH-HQ-002', 'CONFIRMED',
         'HQ002', 'HQ001', DATE '2026-05-18', DATE '2026-05-30', NULL,
         '부산 창고 직납 대기'),
        ('PO-2026-0007', 'VD-004', '동방전장', 'WH-HQ-005', 'CONFIRMED',
         'HQ002', 'HQ001', DATE '2026-05-23', DATE '2026-06-03', NULL,
         '대구 창고 전장 부품 보충'),
        ('PO-2026-0008', 'VD-005', '코리아타이어', 'WH-HQ-003', 'DRAFT',
         'HQ002', NULL, NULL, NULL, NULL, '광주 창고 타이어 · 작성 중')
), inserted_orders AS (
    INSERT INTO purchase_orders (
        po_number, vendor_id, vendor_name_snapshot, target_warehouse_code, status,
        created_by, confirmed_by, confirmed_date, expected_arrival_date, received_date, note
    )
    SELECT seed.po_number, vendor.id, seed.vendor_name, seed.warehouse_code, seed.status,
           seed.created_by, seed.confirmed_by, seed.confirmed_date, seed.expected_arrival_date,
           seed.received_date, seed.note
    FROM seed_orders AS seed
    LEFT JOIN vendors AS vendor ON vendor.vendor_code = seed.vendor_code
    ON CONFLICT (po_number) DO NOTHING
    RETURNING id, po_number
)
INSERT INTO purchase_order_lines (
    po_id, line_no, sku, name_snapshot, unit_snapshot,
    unit_price_snapshot, ordered_quantity, received_quantity
)
SELECT inserted.id, line.line_no, line.sku, line.name, line.unit,
       line.price, line.quantity, line.received_quantity
FROM (
    VALUES
        ('PO-2026-0001', 1, 'ENG-OIL-5W30-1L', '엔진오일 5W-30 1L', 'EA', 8000, 200, 200),
        ('PO-2026-0001', 2, 'OIL-FLT-001', '오일필터', 'EA', 3000, 300, 300),
        ('PO-2026-0001', 3, 'BRK-PAD-RR-001', '브레이크 패드 (후륜)', 'SET', 32000, 50, 50),
        ('PO-2026-0002', 1, 'BRK-PAD-FR-001', '브레이크 패드 (전륜)', 'SET', 36000, 30, 30),
        ('PO-2026-0002', 2, 'BRK-DSC-FR-001', '브레이크 디스크 (전륜)', 'EA', 62000, 20, 20),
        ('PO-2026-0003', 1, 'AIR-FLT-002', '에어필터', 'EA', 4000, 150, 0),
        ('PO-2026-0003', 2, 'CAB-FLT-003', '캐빈필터', 'EA', 7500, 100, 0),
        ('PO-2026-0003', 3, 'FUEL-FLT-004', '연료필터', 'EA', 11500, 50, 0),
        ('PO-2026-0004', 1, 'RLY-12V-30A-01', '릴레이 12V 30A', 'EA', 7500, 100, 0),
        ('PO-2026-0004', 2, 'IGN-COIL-V6-01', '점화코일 V6 엔진용', 'EA', 42000, 20, 0),
        ('PO-2026-0005', 1, 'TIR-205-55-16', '타이어 205/55 R16', 'EA', 88000, 30, 0),
        ('PO-2026-0005', 2, 'TIR-225-45-17', '타이어 225/45 R17', 'EA', 125000, 20, 0),
        ('PO-2026-0006', 1, 'BRK-PAD-FR-001', '브레이크 패드 (전륜)', 'SET', 35400, 40, 0),
        ('PO-2026-0006', 2, 'BRK-DSC-FR-001', '브레이크 디스크 (전륜)', 'EA', 62600, 15, 0),
        ('PO-2026-0007', 1, 'BAT-12V-60', '배터리 12V 60Ah', 'EA', 87400, 20, 0),
        ('PO-2026-0007', 2, 'O2-SNS-UP-01', '산소센서 (상류)', 'EA', 62600, 10, 0),
        ('PO-2026-0008', 1, 'TIR-205-55-16', '타이어 205/55 R16', 'EA', 87400, 20, 0),
        ('PO-2026-0008', 2, 'TIR-225-45-17', '타이어 225/45 R17', 'EA', 124200, 12, 0)
) AS line(po_number, line_no, sku, name, unit, price, quantity, received_quantity)
JOIN inserted_orders AS inserted ON inserted.po_number = line.po_number;
