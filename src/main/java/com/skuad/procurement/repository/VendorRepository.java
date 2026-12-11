package com.skuad.procurement.repository;

import com.skuad.procurement.entity.Vendor;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.List;
import java.util.Optional;

public interface VendorRepository extends JpaRepository<Vendor, Long> {

    boolean existsByVendorCode(String vendorCode);
    Optional<Vendor> findByVendorCode(String vendorCode);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Vendor> findForUpdateByVendorCode(String vendorCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Vendor> findForUpdateById(Long id);

    List<Vendor> findAllByActiveTrueOrderByVendorCodeAsc();
}
