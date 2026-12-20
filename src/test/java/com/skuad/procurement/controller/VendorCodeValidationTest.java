package com.skuad.procurement.controller;

import com.skuad.procurement.entity.Vendor;
import com.skuad.procurement.exception.ApiExceptionHandler;
import com.skuad.procurement.repository.VendorRepository;
import com.skuad.procurement.service.VendorService;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class VendorCodeValidationTest {

    private static final String VENDORS_PATH = "/api/vendors";
    private static final String VENDOR_PATH = VENDORS_PATH + "/{vendorCode}";
    private static final String VENDOR_NAME = "한라엔진부품";
    private static final String LEGACY_VENDOR_CODE = "ddddd";

    @Mock
    private VendorRepository vendorRepository;

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new VendorController(new VendorService(vendorRepository)))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @ParameterizedTest
    @ValueSource(strings = {"VD-001", "VD-1000"})
    void createsVendorWithValidCode(String code) throws Exception {
        when(vendorRepository.saveAndFlush(any(Vendor.class))).thenAnswer(invocation -> invocation.getArgument(0));

        mockMvc.perform(withBody(post(VENDORS_PATH), code))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.vendorCode").value(code));
    }

    @ParameterizedTest
    @CsvSource({"VD-001, VD-001", "ddddd, VD-1000"})
    void updatesVendorWithValidBodyCode(String currentCode, String newCode) throws Exception {
        Vendor vendor = Vendor.builder().vendorCode(currentCode).name("이전 이름").build();
        when(vendorRepository.findForUpdateByVendorCode(currentCode)).thenReturn(Optional.of(vendor));
        when(vendorRepository.saveAndFlush(vendor)).thenReturn(vendor);

        mockMvc.perform(withBody(patch(VENDOR_PATH, currentCode), newCode))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.vendorCode").value(newCode))
                .andExpect(jsonPath("$.data.name").value(VENDOR_NAME));

        verify(vendorRepository).saveAndFlush(vendor);
        assertEquals(newCode, vendor.getVendorCode());
    }

    @ParameterizedTest
    @MethodSource("invalidCodes")
    void rejectsInvalidCodeOnCreation(String code) throws Exception {
        assertInvalidCode(post(VENDORS_PATH), code);
    }

    @ParameterizedTest
    @MethodSource("invalidCodes")
    void rejectsInvalidBodyCodeOnUpdate(String code) throws Exception {
        assertInvalidCode(patch(VENDOR_PATH, LEGACY_VENDOR_CODE), code);
    }

    @Test
    void keepsDuplicateCodeErrorForAValidFormat() throws Exception {
        String code = "VD-007";
        when(vendorRepository.existsByVendorCode(code)).thenReturn(true);

        mockMvc.perform(withBody(post(VENDORS_PATH), code))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("VENDOR_CODE_DUPLICATE"));

        verify(vendorRepository, never()).saveAndFlush(any(Vendor.class));
    }

    private static Stream<String> invalidCodes() {
        return Stream.of("ddddd", "vd-001", "VD-01", "VD-01A", "VD001", "active-options",
                " VD-001", "VD-001 ", "VD-００１", "");
    }

    private void assertInvalidCode(MockHttpServletRequestBuilder request, String code) throws Exception {
        mockMvc.perform(withBody(request, code))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.error.details.vendorCode").isString());

        verifyNoInteractions(vendorRepository);
    }

    private MockHttpServletRequestBuilder withBody(MockHttpServletRequestBuilder request, String code) {
        return request.contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(Map.of("vendorCode", code, "name", VENDOR_NAME)));
    }
}
