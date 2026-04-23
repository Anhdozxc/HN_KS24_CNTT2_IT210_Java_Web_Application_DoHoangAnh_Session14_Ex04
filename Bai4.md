# BÀI TẬP 4 - Hệ thống Quản lý Giỏ hàng tạm và Đồng bộ Kho

## 1) Phân tích I/O

### Đầu vào (Input)
- Thông tin checkout: `customerName`, danh sách `productIds`, `quantities`.
- Hành động đơn giữ chỗ: `pay(reservationId)` hoặc `cancel(reservationId)`.
- Tác vụ nền (scheduler): thời gian hiện tại để quét đơn quá hạn.

### Kết quả đầu ra (Output)
- Tạo đơn `PENDING` giữ hàng 15 phút, đồng thời trừ kho tạm thời.
- Thanh toán thành công: chuyển `PAID`, giữ nguyên số kho đã trừ.
- Hủy hoặc quá hạn: chuyển `CANCELLED/EXPIRED`, hoàn kho tự động.
- Nếu lỗi nghiệp vụ (không đủ kho, sản phẩm bị gỡ): rollback transaction, dữ liệu không bị lệch.

## 2) Đề xuất 2 giải pháp

### Giải pháp 1: Transaction + trạng thái `PENDING`
- Khi checkout: mở transaction ngắn, lock dòng sản phẩm, trừ kho, tạo reservation `PENDING` có `expiresAt=now+15m`.
- Khi pay/cancel: cập nhật trạng thái theo nghiệp vụ trong transaction ngắn.
- Không giữ transaction 15 phút nên tránh long-running transaction.

### Giải pháp 2: Scheduler quét đơn quá hạn để hoàn kho
- Tạo scheduled task chạy mỗi 1 phút.
- Quét đơn `PENDING` có `expiresAt < now`, rồi hoàn kho và đổi trạng thái `EXPIRED`.
- Từng đơn xử lý tách biệt, lỗi một đơn không dừng toàn bộ job.

> Trong project này triển khai **kết hợp**: checkout dùng transaction + scheduler để hoàn kho tự động.

## 3) So sánh 2 giải pháp

| Tiêu chí | Transaction + PENDING | Scheduler quét hoàn kho |
|---|---|---|
| Tốc độ xử lý | Xử lý rất nhanh ngay tại thời điểm người dùng checkout / thanh toán / hủy đơn | Xử lý theo từng đợt (batch), nên sẽ có độ trễ tùy theo chu kỳ chạy của scheduler |
| Độ an toàn dữ liệu | Rất cao do tận dụng transaction (ACID), rollback rõ ràng nếu có lỗi | Vẫn đảm bảo an toàn nếu thiết kế đúng transaction và cơ chế lock |
| Tài nguyên | Ít tốn tài nguyên vì transaction diễn ra nhanh, không kéo dài | Tốn thêm tài nguyên cho job chạy nền (scheduler) nhưng không đáng kể |
| Độ phức tạp | Mức trung bình, chủ yếu xử lý logic trong transaction | Mức trung bình, nhưng phải quản lý thêm luồng nền và theo dõi log |

## 4) Chốt lựa chọn
- Chọn mô hình: **Transaction ngắn cho checkout/pay/cancel + Scheduler để xử lý quá hạn**.
- Lý do: phù hợp hệ thống thương mại điện tử truy cập cao, tránh treo DB do transaction dài, vẫn đảm bảo đồng bộ kho tự động.

## 5) Bẫy dữ liệu và cách xử lý
- **Sản phẩm bị xóa khi hoàn kho**: `ReservationItem` lưu `productId` dạng snapshot; khi hoàn kho nếu không còn product thì bỏ qua item đó, không làm hỏng toàn bộ transaction.
- **Session khách timeout**: dữ liệu giữ hàng không phụ thuộc session, vì lưu trong DB (`Reservation` + `expiresAt`), scheduler vẫn hoàn kho đúng hạn.

## 6) Flowchart luồng chính

```mermaid
flowchart TD
    A[Người dùng Checkout] --> B[Validate input]
    B --> C[BEGIN TRANSACTION]
    C --> D[Lock từng Product]
    D --> E{Đủ kho và active?}
    E -- Không --> F[Throw BusinessException]
    F --> G[ROLLBACK]
    E -- Có --> H[Trừ kho + tạo Reservation PENDING]
    H --> I[COMMIT]

    I --> J[Chờ người dùng thanh toán]
    J --> K{Trong 15 phút?}
    K -- Có --> L[Pay: đổi trạng thái PAID]
    K -- Không --> M[Scheduler quét quá hạn]
    M --> N[Hoàn kho + đổi EXPIRED]
```

