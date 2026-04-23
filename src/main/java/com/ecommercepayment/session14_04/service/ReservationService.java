package com.ecommercepayment.session14_04.service;

import com.ecommercepayment.session14_04.entity.Product;
import com.ecommercepayment.session14_04.entity.Reservation;
import com.ecommercepayment.session14_04.entity.ReservationItem;
import com.ecommercepayment.session14_04.entity.ReservationStatus;
import com.ecommercepayment.session14_04.exception.BusinessException;
import com.ecommercepayment.session14_04.repository.ProductRepository;
import com.ecommercepayment.session14_04.repository.ReservationRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReservationService {

    private static final int RESERVE_MINUTES = 15;

    private final ProductRepository productRepository;
    private final ReservationRepository reservationRepository;

    public ReservationService(ProductRepository productRepository, ReservationRepository reservationRepository) {
        this.productRepository = productRepository;
        this.reservationRepository = reservationRepository;
    }

    public List<Product> getAllProducts() {
        return productRepository.findAll();
    }

    public List<Reservation> getAllReservations() {
        return reservationRepository.findAll();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Reservation checkout(String customerName, List<Long> productIds, List<Integer> quantities) {
        validateCheckoutInput(customerName, productIds, quantities);

        // Gộp dữ liệu theo productId để tránh trùng dòng khi người dùng submit form.
        Map<Long, Integer> mergedItems = mergeItems(productIds, quantities);
        if (mergedItems.isEmpty()) {
            throw new BusinessException("Bạn chưa chọn sản phẩm nào để checkout.");
        }

        Reservation reservation = new Reservation();
        reservation.setCustomerName(customerName.trim());
        reservation.setStatus(ReservationStatus.PENDING);
        reservation.setCreatedAt(LocalDateTime.now());
        reservation.setExpiresAt(LocalDateTime.now().plusMinutes(RESERVE_MINUTES));

        BigDecimal total = BigDecimal.ZERO;

        // Mỗi sản phẩm được lock khi trừ kho để đảm bảo không oversell.
        for (Map.Entry<Long, Integer> entry : mergedItems.entrySet()) {
            Product product = productRepository.findByIdForUpdate(entry.getKey())
                .orElseThrow(() -> new BusinessException("Sản phẩm ID " + entry.getKey() + " không tồn tại."));

            if (!Boolean.TRUE.equals(product.getActive())) {
                throw new BusinessException("Sản phẩm " + product.getName() + " đã bị gỡ khỏi danh mục.");
            }

            int quantity = entry.getValue();
            if (product.getStock() < quantity) {
                throw new BusinessException("Kho không đủ cho sản phẩm " + product.getName() + ". Còn " + product.getStock());
            }

            product.setStock(product.getStock() - quantity);

            ReservationItem item = new ReservationItem();
            item.setProductId(product.getId());
            item.setProductNameSnapshot(product.getName());
            item.setUnitPrice(product.getPrice());
            item.setQuantity(quantity);
            reservation.addItem(item);

            total = total.add(product.getPrice().multiply(BigDecimal.valueOf(quantity)));
        }

        reservation.setTotalAmount(total);
        return reservationRepository.save(reservation);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void payReservation(Long reservationId) {
        Reservation reservation = reservationRepository.findByIdForUpdate(reservationId)
            .orElseThrow(() -> new BusinessException("Không tìm thấy đơn giữ chỗ ID " + reservationId));

        // Nếu quá hạn thì ưu tiên chuyển EXPIRED + hoàn kho trước khi báo lỗi.
        if (isExpiredPending(reservation)) {
            expireReservationInternal(reservation);
            throw new BusinessException("Đơn đã quá 15 phút, hệ thống đã hoàn kho.");
        }

        if (reservation.getStatus() != ReservationStatus.PENDING) {
            throw new BusinessException("Chỉ đơn PENDING mới được thanh toán.");
        }

        reservation.setStatus(ReservationStatus.PAID);
        reservation.setPaidAt(LocalDateTime.now());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void cancelReservation(Long reservationId) {
        Reservation reservation = reservationRepository.findByIdForUpdate(reservationId)
            .orElseThrow(() -> new BusinessException("Không tìm thấy đơn giữ chỗ ID " + reservationId));

        if (reservation.getStatus() != ReservationStatus.PENDING) {
            throw new BusinessException("Chỉ đơn PENDING mới được hủy.");
        }

        releaseStock(reservation);
        reservation.setStatus(ReservationStatus.CANCELLED);
        reservation.setCancelledAt(LocalDateTime.now());
    }

    // REQUIRES_NEW giúp mỗi đơn quá hạn chạy transaction riêng, hỏng 1 đơn không ảnh hưởng đơn khác.
    @Transactional(isolation = Isolation.READ_COMMITTED, propagation = Propagation.REQUIRES_NEW)
    public void expireReservation(Long reservationId) {
        Reservation reservation = reservationRepository.findByIdForUpdate(reservationId)
            .orElseThrow(() -> new BusinessException("Không tìm thấy đơn giữ chỗ ID " + reservationId));

        if (isExpiredPending(reservation)) {
            expireReservationInternal(reservation);
        }
    }

    public List<Long> getExpiredPendingReservationIds() {
        List<Reservation> expiredReservations = reservationRepository.findByStatusAndExpiresAtBefore(
            ReservationStatus.PENDING,
            LocalDateTime.now()
        );

        List<Long> ids = new ArrayList<>();
        for (Reservation reservation : expiredReservations) {
            ids.add(reservation.getId());
        }
        return ids;
    }

    private boolean isExpiredPending(Reservation reservation) {
        return reservation.getStatus() == ReservationStatus.PENDING
            && reservation.getExpiresAt().isBefore(LocalDateTime.now());
    }

    private void expireReservationInternal(Reservation reservation) {
        releaseStock(reservation);
        reservation.setStatus(ReservationStatus.EXPIRED);
        reservation.setCancelledAt(LocalDateTime.now());
    }

    private void releaseStock(Reservation reservation) {
        // Bẫy dữ liệu: nếu product đã bị xóa thì bỏ qua item đó, tránh rollback toàn bộ.
        for (ReservationItem item : reservation.getItems()) {
            productRepository.findByIdForUpdate(item.getProductId())
                .ifPresent(product -> product.setStock(product.getStock() + item.getQuantity()));
        }
    }

    private Map<Long, Integer> mergeItems(List<Long> productIds, List<Integer> quantities) {
        Map<Long, Integer> merged = new LinkedHashMap<>();
        for (int i = 0; i < productIds.size(); i++) {
            Long productId = productIds.get(i);
            Integer quantity = quantities.get(i);

            if (productId == null || quantity == null || quantity <= 0) {
                continue;
            }

            merged.put(productId, merged.getOrDefault(productId, 0) + quantity);
        }
        return merged;
    }

    private void validateCheckoutInput(String customerName, List<Long> productIds, List<Integer> quantities) {
        if (customerName == null || customerName.trim().isEmpty()) {
            throw new BusinessException("Tên khách hàng không được để trống.");
        }

        if (productIds == null || quantities == null || productIds.size() != quantities.size()) {
            throw new BusinessException("Dữ liệu giỏ hàng không hợp lệ.");
        }
    }
}
