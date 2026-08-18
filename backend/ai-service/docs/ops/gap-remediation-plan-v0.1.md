# Nhật ký vận hành — Gap & bug ở service ngoài (ai-service v0.1)

> Danh sách đầy đủ 8 gap + mức độ chặn → xem [api-contract-v0.1.md §6](../spec/api-contract-v0.1.md#6-phụ-lục--gap-cần-giải-quyết-trước-khi-build-xếp-theo-mức-chặn) (nguồn duy nhất cho bảng gap — không lặp lại ở đây). File này chỉ giữ phần **không có** ở đó: trạng thái đã-fix-hay-chưa, và bug phát hiện thêm lúc test thật.

## Trạng thái — gap trong danh sách api-contract §6

| Gap (số theo api-contract §6) | Trạng thái |
|---|---|
| #1 — Redis event thiếu message id | ✅ Xong, test qua (`message_event.go` +field `id`) |
| #2 — Thiếu endpoint đổi status `PENDING_AGENT` | ✅ Xong, test qua (`PATCH /conversations/{id}/status`, allowlist `BOT_HANDLED→PENDING_AGENT`) |
| #6 — `GET /contacts/{id}` không lọc tenant | ✅ Xong, test qua auth flow thật — gateway verify membership fail-closed + `contact-service`/`conversation-service` lọc `tenant_id` |
| #3, #4, #5, #7, #8 | Chưa làm — không chặn v0.1, chi tiết lý do xem api-contract §6 |

## Việc đã làm thêm — không nằm trong danh sách api-contract §6

Hai việc này thuộc diện an ninh chung của hệ thống (không riêng ai-service), phát hiện lúc test tay thay vì lúc soạn hợp đồng:

| Việc | Trạng thái |
|---|---|
| Cổng service publish thẳng ra host (contact/conversation/channel/message-service lộ `ports:` ra ngoài container network) | ✅ Xong, test qua — đã bỏ `ports:` khỏi 4 service này trong `docker-compose.yml` |
| Không lọc tenant ở tầng resource — IDOR (`contact-service`/`conversation-service` trả bất kỳ record nào bất kể tenant) | ✅ Xong, test qua auth flow thật — gateway verify membership fail-closed + 2 service lọc `tenant_id` |

Commit code: `fix: enforce tenant isolation across gateway/contact/conversation-service, fix unreadCount default and silent exception logging`.

## Bug phát hiện thêm trong lúc test — đã sửa

| Bug | Vị trí | Ghi chú |
|---|---|---|
| `createConversation()` luôn lỗi 500 | `Conversation.java` — `unreadCount` thiếu `@Builder.Default` | Fix 1 dòng, test qua |
| Exception bị nuốt, không log | `GlobalExceptionHandler.java` | Thêm SLF4J `log.error`, test qua |
| `X-User-Id` luôn `null` ở gateway | `AuthorizationFilter.java` | `userHeaderFilter` (SecurityConfig) chạy trước bước authentication nên không set được header — workaround: `AuthorizationFilter` tự lấy `userId` từ `exchange.getPrincipal()`, không phụ thuộc header nữa. Test qua. |

## Bug phát hiện thêm — chưa sửa, cần quyết định riêng

| Bug | Vị trí | Vì sao chưa sửa |
|---|---|---|
| `userHeaderFilter` không bao giờ set `X-User-Id` cho **service phía sau** (chỉ gateway tự vá cho chính nó ở trên) | `SecurityConfig.java` — `addFilterBefore(userHeaderFilter(), AUTHENTICATION)` sai thứ tự, cần đổi `addFilterAfter` | Chưa có service nào tiêu thụ header này nên chưa gây lỗi thật; sửa gốc ảnh hưởng toàn gateway, rộng hơn phạm vi đã thống nhất — cần bạn quyết định có làm không |
| MongoDB Atlas TLS handshake lỗi (`message-service`, `notification-service`) | Hạ tầng — IP `14.187.94.63` (lúc test) nhiều khả năng chưa nằm trong Network Access List của Atlas | Không sửa được từ code, cần bạn vào Atlas console. **Mức độ quan trọng tăng lên** (2026-08-09): đã dọn bỏ hẳn container `mongodb` local + volume khỏi `docker-compose.yml`/`.env`/`.env.example` (theo yêu cầu — chuẩn hoá 100% dùng Atlas, không giữ fallback local nữa). Nghĩa là **hết đường vòng** — Atlas phải kết nối được thì `message-service`/`notification-service` mới chạy được, kể cả lúc dev. Lúc test #1 (P0) tôi từng tạo container tạm trỏ mongo local để né lỗi này — cách đó **không còn tái dùng được** vì mongo local đã bị xoá; muốn test tạm trong lúc chờ fix Atlas thì phải tự dựng 1 container mongo rời (không phải một phần của stack chính) mỗi lần cần. |

## Còn lại (P2, không gấp)

Làm khi đụng tới, không cần chặn tiến độ ai-service:
- **#3**: thêm `GET /api/v1/messages/:messageId` ở message-service.
- **#4**: thêm field `tenantId` vào `ConversationDetailResponse`.
- **#5**: thêm field `channelId` vào `ConversationDetailResponse` — bắt buộc trước khi làm đa kênh v0.2.
- **#8**: whitelist validate `sender_type`/`direction` ở `message_dto.go` nếu muốn chặt hơn.
