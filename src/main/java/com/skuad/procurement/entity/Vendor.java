package com.skuad.procurement.entity;


import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "vendors")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Vendor {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Setter
    @Column(name = "vendor_code", nullable = false)
    private String vendorCode;

    @Setter
    @Column(nullable = false)
    private String name;

    @Setter
    @Column(name = "contact_person")
    private String contactPerson;

    @Setter
    private String phone;

    @Setter
    private String address;

    @Setter
    @Column(nullable = false)
    private boolean active = true;

    // 빌더에는 등록 요청에서 받는 항목만 넣는다. id는 DB가 생성하고 active는 true로 시작한다.
    @Builder
    private Vendor(String vendorCode, String name, String contactPerson,
                   String phone, String address) {
        this.vendorCode = vendorCode;
        this.name = name;
        this.contactPerson = contactPerson;
        this.phone = phone;
        this.address = address;
    }
}
