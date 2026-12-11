CREATE SEQUENCE purchase_order_number_seq AS BIGINT;

-- Demo orders use 0001 through 0008. Start above those and any existing order number.
SELECT setval(
    'purchase_order_number_seq',
    GREATEST(
        8,
        COALESCE(MAX(SUBSTRING(po_number FROM '^PO-[0-9]{4}-([0-9]+)$')::BIGINT), 0)
    )
)
FROM purchase_orders;
