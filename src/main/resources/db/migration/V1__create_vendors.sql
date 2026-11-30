CREATE TABLE vendors (
                         id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                         vendor_code VARCHAR NOT NULL,
                         name VARCHAR NOT NULL,
                         contact_person VARCHAR,
                         phone VARCHAR,
                         address VARCHAR,
                         active BOOLEAN NOT NULL DEFAULT TRUE,
                         CONSTRAINT uq_vendors_vendor_code UNIQUE (vendor_code)
);