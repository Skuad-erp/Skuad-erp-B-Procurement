package com.skuad.procurement.service;

import com.skuad.procurement.dto.VendorCreateRequest;
import com.skuad.procurement.dto.VendorCreateResponse;
import com.skuad.procurement.entity.Vendor;
import com.skuad.procurement.exception.DuplicateVendorCodeException;
import com.skuad.procurement.repository.VendorRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class VendorService {

    private final VendorRepository vendorRepository;

    @Transactional
    public VendorCreateResponse createVendor(VendorCreateRequest request) {
        // 이미 등록된 코드를 먼저 확인한다. 요청이 동시에 와도 DB의 UNIQUE 제약이 중복 저장을 막는다.
        if(vendorRepository.existsByVendorCode(request.vendorCode())){
            throw new DuplicateVendorCodeException();
        }
        Vendor vendor = Vendor.builder()
                .vendorCode(request.vendorCode())
                .name(request.name())
                .contactPerson(request.contactPerson())
                .phone(request.phone())
                .address(request.address())
                .build();

        Vendor savedVendor;
        try {
            savedVendor = vendorRepository.saveAndFlush(vendor);
        } catch (DataIntegrityViolationException exception) {
            if (exception.getCause() instanceof ConstraintViolationException violation
                    && "uq_vendors_vendor_code".equals(violation.getConstraintName())) {
                throw new DuplicateVendorCodeException();
            }

            throw exception;
        }

        return new VendorCreateResponse(
                savedVendor.getVendorCode(),
                savedVendor.getName(),
                savedVendor.isActive()
        );
    }
}
