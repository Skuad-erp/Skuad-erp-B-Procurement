package com.skuad.procurement.controller;

import com.skuad.procurement.dto.*;
import com.skuad.procurement.entity.Vendor;
import com.skuad.procurement.service.VendorService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@Profile("postgres")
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

    @GetMapping
    public ApiResponse<PageResponse<VendorListItemResponse>> listVendors(
            @Valid @ModelAttribute VendorListRequest request
    ) {
        return ApiResponse.success(
                vendorService.listVendors(request.page(), Integer.parseInt(request.size()))
        );
    }

    @GetMapping("/active-options")
    public ApiResponse<List<VendorOptionResponse>>listActiveVendorOptions(){
        return ApiResponse.success(vendorService.listActiveVendorOptions());
    }
    @GetMapping("/{vendorCode}")
    public ApiResponse<VendorDetailResponse> getVendor(
            @PathVariable("vendorCode") String vendorCode
    ){
        return ApiResponse.success(vendorService.getVendor(vendorCode));
    }
    @PatchMapping("/{vendorCode}")
    public ApiResponse<VendorDetailResponse> updateVendor(
            @PathVariable("vendorCode") String vendorCode,
            @Valid @RequestBody VendorUpdateRequest request
    ) {
        return ApiResponse.success(vendorService.updateVendor(vendorCode, request));
    }

    @PatchMapping("/{vendorCode}/activation")
    public ApiResponse<VendorActivationResponse> updateVendorActivation(
            @PathVariable("vendorCode") String vendorCode,
            @Valid @RequestBody VendorActivationRequest request
    ) {
        boolean active = vendorService.updateVendorActivation(vendorCode, request.active());
        return ApiResponse.success(new VendorActivationResponse(vendorCode, active));
    }
}
