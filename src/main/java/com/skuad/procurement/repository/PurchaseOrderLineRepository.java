package com.skuad.procurement.repository;

import com.skuad.procurement.entity.PurchaseOrderLine;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PurchaseOrderLineRepository extends JpaRepository<PurchaseOrderLine, Long> {
    List<PurchaseOrderLine> findAllByPoIdOrderByLineNoAsc(Long poId);
}
