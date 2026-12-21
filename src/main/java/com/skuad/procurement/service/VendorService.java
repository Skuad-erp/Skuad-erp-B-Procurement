package com.skuad.procurement.service;

import com.skuad.procurement.dto.*;
import com.skuad.procurement.entity.Vendor;
import com.skuad.procurement.exception.DuplicateVendorCodeException;
import com.skuad.procurement.exception.VendorNotFoundException;
import com.skuad.procurement.repository.VendorRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@Profile("postgres")
@RequiredArgsConstructor
public class VendorService {

    private final VendorRepository vendorRepository;

    @Transactional
    public VendorCreateResponse createVendor(VendorCreateRequest request) {
        // 이미 등록된 코드를 먼저 확인한다. 요청이 동시에 와도 DB의 UNIQUE 제약이 중복 저장을 막는다.
        if (vendorRepository.existsByVendorCode(request.vendorCode())) {
            throw new DuplicateVendorCodeException();
        }
        Vendor vendor = Vendor.builder()
                .vendorCode(request.vendorCode())
                .name(request.name())
                .contactPerson(request.contactPerson())
                .phone(request.phone())
                .address(request.address())
                .build();

        Vendor savedVendor = saveVendor(vendor);

        return new VendorCreateResponse(
                savedVendor.getVendorCode(),
                savedVendor.getName(),
                savedVendor.isActive()
        );
    }

    public PageResponse<VendorListItemResponse> listVendors(int page, int size) {
        PageRequest pageable = PageRequest.of(page - 1, size, Sort.by("vendorCode"));

        long offset = pageable.getOffset();
        if (offset > Integer.MAX_VALUE) {
            long totalCount = vendorRepository.count();
            if (offset >= totalCount) {
                int totalPages = Math.toIntExact((totalCount + size - 1) / size);
                return new PageResponse<>(List.of(), totalCount, totalPages);
            }
        }
        Page<VendorListItemResponse> vendors = vendorRepository.findAll(pageable)
                .map(vendor -> new VendorListItemResponse(
                        vendor.getVendorCode(),
                        vendor.getName(),
                        vendor.isActive(),
                        vendor.getContactPerson(),
                        vendor.getPhone(),
                        vendor.getAddress()
                ));
        return new PageResponse<>(
                vendors.getContent(),
                vendors.getTotalElements(),
                vendors.getTotalPages()
        );
    }

    public List<VendorOptionResponse> listActiveVendorOptions() {
        return vendorRepository.findAllByActiveTrueOrderByVendorCodeAsc().stream()
                .map(vendor -> new VendorOptionResponse(vendor.getVendorCode(),
                        vendor.getName()))
                .toList();
    }

    public VendorDetailResponse getVendor(String vendorCode) {
        Vendor vendor = vendorRepository.findByVendorCode(vendorCode)
                .orElseThrow(VendorNotFoundException::new);

        return toDetailResponse(vendor);
    }

    @Transactional
    public VendorDetailResponse updateVendor(String currentVendorCode, VendorUpdateRequest request) {
        Vendor vendor = vendorRepository.findForUpdateByVendorCode(currentVendorCode)
                .orElseThrow(VendorNotFoundException::new);

        if (!vendor.getVendorCode().equals(request.vendorCode())
                && vendorRepository.existsByVendorCode(request.vendorCode())) {
            throw new DuplicateVendorCodeException();
        }

        vendor.setVendorCode(request.vendorCode());
        vendor.setName(request.name());
        vendor.setContactPerson(request.contactPerson());
        vendor.setPhone(request.phone());
        vendor.setAddress(request.address());

        return toDetailResponse(saveVendor(vendor));
    }

    @Transactional
    public boolean updateVendorActivation(String vendorCode, boolean active) {
        Vendor vendor = vendorRepository.findForUpdateByVendorCode(vendorCode)
                .orElseThrow(VendorNotFoundException::new);

        vendor.setActive(active);
        return vendor.isActive();
    }

    private VendorDetailResponse toDetailResponse(Vendor vendor) {
        return new VendorDetailResponse(
                vendor.getVendorCode(),
                vendor.getName(),
                vendor.getContactPerson(),
                vendor.getPhone(),
                vendor.getAddress(),
                vendor.isActive()
        );
    }

    private Vendor saveVendor(Vendor vendor) {
        try {
            return vendorRepository.saveAndFlush(vendor);
        } catch (DataIntegrityViolationException exception) {
            if (exception.getCause() instanceof ConstraintViolationException violation
                    && "uq_vendors_vendor_code".equals(violation.getConstraintName())) {
                throw new DuplicateVendorCodeException();
            }
            throw exception;
        }
    }
}
