package com.skuad.procurement.controller;

import com.skuad.procurement.dto.ApiResponse;
import com.skuad.procurement.dto.VendorCreateRequest;
import com.skuad.procurement.dto.VendorCreateResponse;
import com.skuad.procurement.entity.Vendor;
import com.skuad.procurement.service.VendorService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/vendors")
@RequiredArgsConstructor
public class VendorController {

    private final VendorService vendorService;

    // JSON을 요청 DTO로 바꾸고 필수값을 확인한 뒤 등록 서비스를 호출한다.
    @PostMapping
    public ResponseEntity<ApiResponse<VendorCreateResponse>> createVendor(
            @Valid @RequestBody VendorCreateRequest request
            ) {
        VendorCreateResponse response = vendorService.createVendor(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(response));
    }
}
