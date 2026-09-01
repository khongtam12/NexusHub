# Knowledge Hub — GitHub OAuth Connector (repo riêng tư) — v0.1

> **Bối cảnh.** B4 (`knowledge-b4-github-connector-plan-v0.1.md`) đã ship một connector
> GitHub **chỉ đọc repo công khai, dán tay owner/repo/branch, không đăng nhập**. Phản hồi
> người dùng 2026-08-31: nhìn UI (icon GitHub, tên "GitHub") thì tưởng đây là "đăng nhập
> tài khoản GitHub của tôi rồi chọn repo, kể cả riêng tư" — đúng như Confluence/Notion
> thật của Intercom (OAuth) chứ không phải kiểu "tôi biết toạ độ 1 repo public, dán vào"
> (kiểu Website crawl). Phản hồi hợp lý: B4 chỉ giải đúng 1 trong 2 nhu cầu.
>
> **Đã sửa ngay (2026-08-31, cùng ngày với tài liệu này):** đổi nhãn UI B4 thành
> "GitHub (public repo, no login)" ở mọi điểm chọn — không còn gây hiểu lầm nữa,
> không đổi backend. Xem commit liên quan tới `create-source-modal.tsx`,
> `new-content-entry-modal.tsx`.
>
> **Tài liệu này** đặc tả connector THỨ HAI, đầy đủ: "Connect GitHub account" — OAuth
> thật, đọc được cả repo riêng tư, người dùng chọn repo từ danh sách thay vì gõ tay.
> Đây là kế hoạch để **duyệt trước khi code**, chưa có dòng code nào của tài liệu này
> được viết.

---

## 1. Quyết định lớn nhất: GitHub App hay OAuth App?

Đây là quyết định định hình toàn bộ phần còn lại — nêu riêng trước bảng D# chung.

| | **GitHub App** (đề xuất) | OAuth App (classic) |
|---|---|---|
| Người dùng cấp quyền gì | Cài đặt App vào **đúng những repo họ chọn** lúc cài (kể cả sau này thêm/bớt repo qua chính GitHub) | Xin scope `repo` = đọc/ghi **TOÀN BỘ** repo của tài khoản, public lẫn riêng tư |
| Token | Installation token, hết hạn sau 1 giờ, backend tự làm mới bằng JWT ký bằng private key của App | Access token cá nhân, mặc định KHÔNG hết hạn (trừ khi tự bật) |
| Rate limit | 5000/giờ theo installation | 5000/giờ theo user |
| Vòng đời | Gỡ cài đặt ở phía GitHub là mất quyền ngay, không cần backend làm gì thêm | Phải tự gọi API revoke, hoặc token sống mãi tới khi ai đó revoke tay |
| Độ phức tạp build | Cao hơn: cần đăng ký App, giữ private key, ký JWT, đổi lấy installation token, xử lý hết hạn 1 giờ | Thấp hơn: redirect chuẩn OAuth2, đổi code lấy token 1 lần |

**Đề xuất: GitHub App.** Lý do chính không phải kỹ thuật mà là lòng tin: người dùng
mô tả đúng nhu cầu là "đăng nhập rồi **chọn** repo" — đó chính xác là luồng cài đặt của
GitHub App (chọn "All repositories" hoặc **liệt kê từng repo** ngay trong màn hình GitHub,
trước khi quay lại app của mình). OAuth App xin quyền đọc *toàn bộ* tài khoản ngay từ đầu,
rồi mới để UI của mình tự lọc — xin nhiều hơn cái cần, đúng thứ D1 của B4 đã cố né khi
chọn "không token" cho bản public. Cái giá đánh đổi là build App phức tạp hơn — chấp nhận
được vì đây là hạ tầng dùng lâu dài, không phải tính năng dùng 1 lần.

---

## 2. Bảng quyết định thiết kế

| # | Vấn đề | Quyết định | Lý do |
|---|---|---|---|
| D1 | GitHub App hay OAuth App | **GitHub App** | Xem §1 |
| D2 | Bao nhiêu connection / tenant | **1 connection / tenant** (unique `tenant_id`) cho v1 | Đơn giản hơn hẳn; đa số tenant chỉ có 1 tổ chức GitHub. Nới lên nhiều connection là việc thêm bảng, không phải viết lại — hoãn tới khi có nhu cầu thật |
| D3 | Token lưu ở đâu | **SỬA sau khi bắt tay code (2026-08-31):** GitHub App KHÔNG có khái niệm "refresh token" per-tenant -- installation access token được tạo MỚI mỗi lần bằng JWT ký bởi **private key của App** (1 secret DUY NHẤT cho cả App, đọc từ biến môi trường `GITHUB_APP_PRIVATE_KEY`, không lưu DB) + `installation_id` (không nhạy cảm). Bảng `github_connections` chỉ cần lưu `installationId` dạng THƯỜNG, không mã hoá gì cả. **Bỏ hẳn `SecretCipher`/cột mã hoá** đã đặc tả ban đầu -- đơn giản hoá, không mất chức năng | `KnowledgeSource.config` vẫn là TEXT plaintext, nhưng giờ không có bí mật nào cần giấu trong `github_connections` để phải lo chuyện đó nữa |
| D4 | `KnowledgeSource` liên kết connection thế nào | Thêm field `connectionId` (nullable) vào `GithubConfig`/config JSON. `null` = luồng public cũ (B4, không đổi); có giá trị = luồng authenticated | Không tách `ConnectorKind` mới — 90% logic discovery/upsert của `GithubConnector` (B4) dùng lại nguyên vẹn, chỉ khác cách lấy HTTP header |
| D5 | `SafeHttpFetcher` có cần đổi | **SỬA sau khi bắt tay code P2:** KHÔNG đụng `SafeHttpFetcher` -- viết `GithubApiClient` MỚI, riêng, chỉ dùng cho lời gọi GitHub App có xác thực (installation token exchange -- POST, installation lookup, list repo, và cả Trees API/raw content khi `connectionId` có giá trị) | `SafeHttpFetcher` được thiết kế cho đúng 1 việc: fetch AN TOÀN 1 URL BẤT KỲ do người dùng gõ (SsrfGuard, robots.txt, throttle lịch sự với site lạ) -- nguyên tắc Epic 6 D4 "1 đường fetch" nói về việc không mở đường VÒNG qua SsrfGuard cho URL không đáng tin. GitHub API là host CỐ ĐỊNH, đáng tin, cần POST + header Bearer + không cần throttle tự áp (GitHub tự giới hạn 5000/giờ) -- ép chung vào `SafeHttpFetcher` là nhét 2 mối lo khác hẳn nhau vào 1 class |
| D6 | Trang GitHub App đăng ký ở đâu | Đăng ký thủ công 1 lần trên GitHub (Settings → Developer settings → GitHub Apps), KHÔNG qua API | Việc hành chính ngoài phạm vi code — xem §6 Rủi ro, đây là phụ thuộc ngoài chặn được cả kế hoạch nếu không làm trước |
| D7 | Callback OAuth xác thực thế nào | Tham số `state` = JWT ký bởi backend, payload gồm `tenantId` + nonce hết hạn 10 phút. Callback verify chữ ký + nonce trước khi tin `tenantId` | GitHub redirect về không mang theo session/JWT thường của app — không có `state` ký đúng cách thì ai cũng giả được callback để gắn connection vào nhầm tenant (CSRF cấp tenant) |
| D8 | Liệt kê repo cho người dùng chọn | `GET /installation/repositories` qua GitHub API bằng installation token | Đúng danh sách repo mà App ĐÃ được cấp quyền — không phải gọi `GET /user/repos` (sẽ lộ cả repo App chưa được cấp) |
| D9 | Ngắt kết nối (`Disconnect GitHub`) | Xoá row `github_connections`. `KnowledgeSource` đang tham chiếu `connectionId` đó **giữ nguyên** (không cascade xoá) — lần sync kế tiếp lỗi vì không tìm thấy connection, rơi vào nhánh FAILED sẵn có, source chuyển `BROKEN` | Đúng triết lý bất biến toàn dự án: mất kết nối nguồn KHÔNG được xoá nội dung đã có (giống PDF S3 mất file, giống Website site sập). Disconnect là hành động của người dùng, không nên âm thầm xoá dữ liệu |
| D10 | Installation token hết hạn giữa lúc sync | `GithubConnectionService` tự làm mới token nếu còn <5 phút hiệu lực, TRƯỚC mỗi request, không đợi 401 rồi mới retry | Đơn giản hơn cơ chế retry-on-401, và tránh 1 request thật sự thất bại giữa vòng lặp sync đang chạy |
| D11 | Đặt ở service nào | Toàn bộ nằm trong `knowledge-service` (không tách service `integrations` mới) | Connector GitHub vốn đã ở đây (B3/B4); tách service mới cho 1 connection/tenant là over-engineering ở quy mô hiện tại |
| D12 | Nhiều người trong tenant cùng bấm Connect | Người bấm sau **ghi đè** connection cũ (cùng `tenant_id` UNIQUE) | Đơn giản, đúng nhu cầu thật (1 tenant = 1 tài khoản GitHub tổ chức); không chặn/queue, không thêm UI xử lý xung đột cho ca hiếm |

---

## 3. Mô hình dữ liệu mới

Bảng `github_connections` (cùng khuôn `HelpCenterSettings` — UUID id, `@PrePersist`/`@PreUpdate`):

| Cột | Kiểu | Ghi chú |
|---|---|---|
| `id` | UUID | khoá chính |
| `tenant_id` | chuỗi | **UNIQUE**, không null (D2) |
| `installation_id` | chuỗi | ID cài đặt App phía GitHub, không null. KHÔNG phải bí mật -- không mã hoá (D3 đã sửa) |
| `github_account_login` | chuỗi | tên tổ chức/user GitHub đã cài App — hiển thị "Connected as acme-corp" |
| `connected_by` | chuỗi | userId người bấm Connect |
| `connected_at` | thời điểm | |
| `updated_at` | thời điểm | |

Installation access token (dùng cho mọi request GitHub API) **không lưu ở đâu cả** — tạo
mới theo yêu cầu bằng `installation_id` (cột trên) + `GITHUB_APP_PRIVATE_KEY` (biến môi
trường, secret DUY NHẤT của cả App, không phải per-tenant).

`KnowledgeSource.config` (connectorKind=GITHUB) thêm 1 field tuỳ chọn:

```json
{
  "owner": "acme-corp",
  "repo": "internal-docs",
  "branch": "main",
  "connectionId": "8f2b...-uuid-của-github_connections",
  "includePatterns": [".md", ".mdx"],
  "excludePatterns": [],
  "pruneMissing": false
}
```

Thiếu `connectionId` = repo công khai, luồng B4 không đổi.

---

## 4. Kiến trúc

### 4.1. Backend — thành phần mới

- `model/GithubConnection.java` — entity theo §3.
- `repository/GithubConnectionRepository.java` — `findByTenantId`.
- `service/GithubAppAuth.java` — ký JWT bằng `GITHUB_APP_PRIVATE_KEY`, đổi lấy installation access token qua `POST /app/installations/{id}/access_tokens`. Bean DUY NHẤT biết private key của App.
- `service/GithubConnectionService.java` — CRUD `GithubConnection` (connect/disconnect/lookup) + `getValidAccessToken(tenantId)` (gọi `GithubAppAuth`, cache token trong bộ nhớ tới gần hết hạn theo D10, không đụng DB).
- `controller/GithubConnectionController.java`:
  - `GET /api/v1/knowledge/github/connect` → trả URL cài đặt App (kèm `state` đã ký, D7)
  - `GET /api/v1/knowledge/github/callback` → GitHub redirect về đây, **public** (không qua `X-Tenant-Id` header thường vì GitHub không gửi được) — xác thực hoàn toàn qua `state`
  - `GET /api/v1/knowledge/github/connection` → trạng thái hiện tại (đã connect chưa, connected as ai)
  - `DELETE /api/v1/knowledge/github/connection` → disconnect (D9)
  - `GET /api/v1/knowledge/github/repos` → danh sách repo (D8), phân trang xuyên qua GitHub API
- `service/crawl/SafeHttpFetcher.java` — thêm overload (D5).
- `service/connector/GithubConfig.java`, `GithubConnector.java` (đã có ở B4) — đọc thêm `connectionId`, nếu có thì lấy token qua `GithubConnectionService` và gọi `SafeHttpFetcher.fetch(url, "Bearer " + token)`.

### 4.2. Frontend — thành phần mới

- Thẻ chọn connector thứ 4 (song song "GitHub (public repo)" của B4): **"GitHub (connect account)"**.
- Bấm vào → gọi `GET .../github/connect` → `window.location.href` sang GitHub.
- Route callback `frontend/web/src/app/dashboard/knowledge/github/callback/page.tsx` (mới) — GitHub redirect về đây, gọi backend xác nhận xong thì mở lại modal tạo source ở bước chọn repo.
- Component "chọn repo" (mới) — search/select nạp từ `GET .../github/repos`, thay cho 2 ô Owner/Repository nhập tay của B4. Field Branch giữ nguyên (prefill từ `default_branch` của repo đã chọn).
- Khối "GitHub connection" (đặt ở `manage-sources-page.tsx` hoặc trang cài đặt Knowledge riêng) — hiện "Connected as X", nút Disconnect.

---

## 5. Chia giai đoạn

| Giai đoạn | Nội dung | Nghiệm thu tự động |
|---|---|---|
| **P0** | Đăng ký GitHub App thủ công (§6 rủi ro R1) — lấy App ID, private key, cấu hình callback URL | Không phải code — điều kiện tiên quyết chặn P2 trở đi |
| **P1** | `GithubConnection` entity/repo/service (CRUD thuần) + `GithubAppAuth` (ký JWT, đổi installation token) -- JWT signing test được bằng key giả lập, KHÔNG cần gọi GitHub thật | `mvn test` — unit test JWT signing + service CRUD |
| **P2** | `GithubConnectionController` — luồng connect/callback/disconnect thật, cần App thật từ P0 | Test tay bằng App thật (không mock nổi phần redirect) |
| **P3** | `SafeHttpFetcher` overload + `GithubConnector`/`GithubConfig` đọc `connectionId` | `mvn test` — connector test với token giả lập |
| **P4** | `GET .../github/repos` + frontend repo picker + nút Connect/Disconnect | `tsc`/`lint`/`build` sạch |
| **P5** | Test tay đầy đủ: connect → chọn repo riêng tư → sync ra đúng nội dung → disconnect → source cũ chuyển BROKEN đúng cách, không mất content | Checklist riêng, theo khuôn `knowledge-b4-...-p7-test-guide` |

---

## 6. Rủi ro

| Rủi ro | Mức | Giảm thiểu |
|---|---|---|
| **R1 — Đăng ký GitHub App là thao tác thủ công ngoài code**, cần người có quyền trên 1 GitHub org (hoặc tài khoản cá nhân để test), cấu hình callback URL trỏ đúng domain đang chạy | Cao (chặn cả P2 trở đi) | Làm P0 TRƯỚC, xác nhận xong mới bắt đầu P1. Môi trường local cần callback URL kiểu `http://localhost:PORT/...` — GitHub App cho phép nhiều callback URL nên đăng ký sẵn cả local lẫn production |
| `GITHUB_APP_PRIVATE_KEY` bị mất/lộ | Cao (nhưng KHÔNG per-tenant) | Đây là secret CỦA APP, không phải của từng tenant -- mất thì tạo lại private key mới trên GitHub (App vẫn còn, không cần đăng ký lại từ đầu), cập nhật env var, mọi `installation_id` cũ vẫn dùng được. Lộ thì thu hồi (rotate) private key ngay trên GitHub |
| Installation token hết hạn giữa lúc sync 1 repo lớn (>1 giờ) | Thấp | D10 đã tự refresh trước hạn; nếu vẫn hết hạn giữa chừng, rơi vào nhánh lỗi từng file sẵn có của `GithubConnector` (B4), không sập cả run |
| Người dùng gỡ cài App thẳng từ phía GitHub (không qua nút Disconnect trong app) | Trung bình | `github_connections` KHÔNG tự biết ngay — chỉ phát hiện ở lần sync kế tiếp (401/404 từ GitHub). Chấp nhận độ trễ này ở v1; webhook `installation.deleted` để phát hiện tức thời là cải tiến sau, không phải P0-P5 |

---

## 7. Ngoài phạm vi tài liệu này

- Nhiều connection/tenant (D2) — v1 = 1.
- Webhook `push`/`installation` để sync/phát hiện tức thời — vẫn dùng `nextSyncAt` lịch sẵn có.
- Google Drive (connector khác, kế hoạch riêng).
- Gộp UI "public repo" và "connect account" thành 1 luồng duy nhất — cố ý giữ 2 lựa chọn tách biệt, đúng 2 nhu cầu khác nhau đã nêu ở đầu tài liệu.

---

## 8. Liên hệ tài liệu khác

- `knowledge-b3-source-connector-interface-plan-v0.1.md` — nền `SourceConnector` interface.
- `knowledge-b4-github-connector-plan-v0.1.md` — connector "public repo" đang chạy, D1–D9 của nó vẫn đúng và không đổi.
