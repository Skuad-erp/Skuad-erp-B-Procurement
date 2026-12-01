package com.skuad.procurement.repository;

import com.skuad.procurement.entity.Vendor;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface VendorRepository extends JpaRepository<Vendor, Long> {

    boolean existsByVendorCode(String vendorCode);
    Optional<Vendor> findByVendorCode(String vendorCode);
}