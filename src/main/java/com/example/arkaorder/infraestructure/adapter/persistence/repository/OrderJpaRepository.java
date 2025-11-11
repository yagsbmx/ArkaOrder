package com.example.arkaorder.infraestructure.adapter.persistence.repository;

import com.example.arkaorder.domain.enums.OrderStatus;
import com.example.arkaorder.infraestructure.adapter.persistence.entity.OrderEntity;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;

@Repository
public interface OrderJpaRepository extends JpaRepository<OrderEntity, Long> {

    List<OrderEntity> findByStatus(OrderStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM OrderEntity o WHERE o.id = :id")
    Optional<OrderEntity> findByIdForUpdate(@Param("id") Long id);

    boolean existsByIdAndStatus(Long id, OrderStatus status);
}

