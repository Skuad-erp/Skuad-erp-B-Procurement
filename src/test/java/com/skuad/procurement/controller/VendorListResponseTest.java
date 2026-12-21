package com.skuad.procurement.controller;

import com.skuad.procurement.entity.Vendor;
import com.skuad.procurement.repository.VendorRepository;
import com.skuad.procurement.service.VendorService;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class VendorListResponseTest {

    private static final String VENDORS_PATH = "/api/vendors";

    @Mock
    private VendorRepository vendorRepository;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new VendorController(new VendorService(vendorRepository)))
                .build();
    }

    @Test
    void returnsContactFieldsIncludingNullValuesInThePagedList() throws Exception {
        Vendor withContact = vendorWithContact();
        Vendor withoutContact = Vendor.builder()
                .vendorCode("VD-012")
                .name("보람부품")
                .build();
        withoutContact.setActive(false);
        PageRequest pageable = PageRequest.of(1, 10, Sort.by("vendorCode"));
        when(vendorRepository.findAll(pageable))
                .thenReturn(new PageImpl<>(List.of(withContact, withoutContact), pageable, 12));

        mockMvc.perform(get(VENDORS_PATH).param("page", "2").param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].vendorCode").value("VD-011"))
                .andExpect(jsonPath("$.data.items[0].name").value("가온부품"))
                .andExpect(jsonPath("$.data.items[0].active").value(true))
                .andExpect(jsonPath("$.data.items[0].contactPerson").value("테스트 담당자"))
                .andExpect(jsonPath("$.data.items[0].phone").value("02-1234-5678"))
                .andExpect(jsonPath("$.data.items[0].address").value("서울시 강남구"))
                .andExpect(jsonPath("$.data.items[1].vendorCode").value("VD-012"))
                .andExpect(jsonPath("$.data.items[1].active").value(false))
                .andExpect(jsonPath("$.data.items[1].contactPerson").value(nullValue()))
                .andExpect(jsonPath("$.data.items[1].phone").value(nullValue()))
                .andExpect(jsonPath("$.data.items[1].address").value(nullValue()))
                .andExpect(jsonPath("$.data.totalCount").value(12))
                .andExpect(jsonPath("$.data.totalPages").value(2));
    }

    @Test
    void keepsTheDetailFieldsAvailableForTheEditDialog() throws Exception {
        Vendor vendor = vendorWithContact();
        when(vendorRepository.findByVendorCode(vendor.getVendorCode())).thenReturn(Optional.of(vendor));

        mockMvc.perform(get(VENDORS_PATH + "/{vendorCode}", vendor.getVendorCode()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.vendorCode").value("VD-011"))
                .andExpect(jsonPath("$.data.contactPerson").value("테스트 담당자"))
                .andExpect(jsonPath("$.data.phone").value("02-1234-5678"))
                .andExpect(jsonPath("$.data.address").value("서울시 강남구"));
    }

    private Vendor vendorWithContact() {
        return Vendor.builder()
                .vendorCode("VD-011")
                .name("가온부품")
                .contactPerson("테스트 담당자")
                .phone("02-1234-5678")
                .address("서울시 강남구")
                .build();
    }
}
