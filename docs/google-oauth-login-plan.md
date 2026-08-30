# Kế hoạch triển khai đăng nhập bằng Google (Identity Service)

## 1. Hiện trạng (đã đọc code trước khi lập kế hoạch)

- `AuthController` (`backend/identity-service/.../controller/AuthController.java`) hiện có các endpoint:
  `POST /login`, `POST /register`, `POST /verify-otp`, `POST /resend-otp`, `GET /me`,
  `POST /refresh`, `POST /logout`, `POST /change-password`, `PUT /active-tenant`.
- `login` trả về `ApiResponse.success(Map.of("userId", ..., "authenticated", ...))` và set
  cookie `access_token` / `refresh_token` (HttpOnly) qua `CookieUtil.setAuthCookies`.
- `User` entity **đã có sẵn 2 cột** `googleId` và `githubId` (unique, nullable) — DB không cần migration.
- `AuthenticationService.authenticate()` so khớp password bằng BCrypt, sinh access/refresh JWT
  (HS512, ký bằng `jwt.signer-key`), lưu refresh token hash vào `UserRefreshToken`.
- `register()` ngoài tạo `User` còn gọi `WorkSpaceClient.createTenant` + `MembershipClient.create`
  để tạo workspace mặc định, và gửi OTP qua RabbitMQ để verify email → set `ACTIVE`.
- `SecurityConfig` (identity-service) whitelist các path public; `api-gateway`
  (`apigateway/config/SecurityConfig.java`) cũng có **whitelist riêng** cho các path auth công khai
  (`publicFilterChain`) — route `/api/v1/auth/**` đã trỏ tới identity-service nên **không cần thêm route
  mới**, chỉ cần thêm path vào whitelist public của gateway.
- Frontend: `login-page.tsx` đã có sẵn nút "Sign in with Google" (hiện chỉ set lỗi
  "chưa hỗ trợ"). `auth.service.ts` gọi `/auth/login`, `/auth/me` qua `apiClient` (cookie-based).
- pom.xml có dependency `spring-boot-starter-oauth2-client` **đang bị comment**, gợi ý nhóm từng
  cân nhắc OAuth2 flow chuẩn nhưng chưa dùng.

**Nguyên tắc bắt buộc:** không đổi shape response của các endpoint hiện có
(`/login`, `/me`, `/refresh`, ...). Đăng nhập Google sẽ là **endpoint mới**, tái dùng
`AuthenticationResponse` + `CookieUtil` để hành vi phía client (cookie, `/me`) giống hệt login thường.

## 2. Chọn kiến trúc: Google Identity Services (ID token) — không dùng OAuth2 redirect flow

Có 2 cách phổ biến:

| Cách | Mô tả | Đánh giá cho NexusHub |
|---|---|---|
| **A. GIS ID token (đề xuất)** | FE dùng Google Identity Services JS SDK để lấy `id_token` (JWT do Google ký), gửi lên BE bằng `POST /api/v1/auth/google { idToken }`. BE verify chữ ký + `aud`/`exp` với Google, map sang `User`, phát JWT nội bộ + set cookie như login thường. | Không cần redirect qua gateway, không cần session server-side, khớp kiến trúc SPA (Next.js) + REST microservice hiện tại, không cần `spring-boot-starter-oauth2-client`/`client-secret`. Rủi ro thấp, dễ test. |
| B. OAuth2 Authorization Code redirect | BE (hoặc gateway) redirect sang Google, nhận `code`, đổi lấy token bằng `client-secret`. | Phức tạp hơn nhiều với reverse-proxy gateway (Cloud Gateway) + cookie domain, cần thêm session/state, cần bật lại `spring-boot-starter-oauth2-client`. Không cần thiết cho SPA thuần. |

→ Chọn **phương án A**. Đây cũng đúng với việc nút Google trên FE vốn được thiết kế như một nút bấm
client-side (không phải link `<a href>` redirect).

## 3. Chuẩn bị Google Cloud Console

1. Tạo OAuth Client ID loại **Web application** trong Google Cloud Console.
2. **Authorized JavaScript origins**: `http://localhost:3000` (dev FE). **Không tạo Client ID riêng
   cho từng môi trường** — dùng chung **1 Client ID duy nhất** cho cả dev/staging/production, chỉ
   thêm thêm domain production vào danh sách origin của cùng client đó khi cần
   (ví dụ thêm `https://app.nexushub.com`). Đây là thao tác trên **Google Console UI**, không đụng
   tới file code hay redeploy nào — đúng tinh thần "chuyển production chỉ sửa 1 chỗ".
3. Không cần "Authorized redirect URIs" (không dùng redirect flow).
4. Lấy `Client ID` (không cần `Client secret` vì chỉ verify ID token).
5. Lưu `GOOGLE_CLIENT_ID` vào:
   - `backend/identity-service/.env` (biến `GOOGLE_CLIENT_ID`) — dùng để verify `aud`.
   - `frontend/web/.env.local` (biến `NEXT_PUBLIC_GOOGLE_CLIENT_ID`) — dùng để init GIS SDK.
   - **Giá trị giống hệt nhau ở mọi môi trường** (dev/staging/prod) vì dùng chung 1 Client ID
     → khi deploy production, 2 biến này **không cần đổi giá trị**, chỉ cần tồn tại trong env của
     môi trường đó (copy từ `.env.example`).

## 4. Backend — identity-service

### 4.1. Dependency (`pom.xml`)
Thêm thư viện verify ID token của Google (xác thực chữ ký cục bộ qua JWK cache của Google,
không cần gọi network mỗi lần login):

```xml
<dependency>
    <groupId>com.google.api-client</groupId>
    <artifactId>google-api-client</artifactId>
    <version>2.7.0</version>
</dependency>
```
*(Không cần bật lại `spring-boot-starter-oauth2-client` đang bị comment — không dùng tới.)*

### 4.2. Config
- `application.properties`: thêm `google.oauth.client-id=${GOOGLE_CLIENT_ID:}`.
- Bean `GoogleIdTokenVerifier` (trong `AuthenticationService` hoặc 1 `@Configuration` mới
  `GoogleAuthConfig`), audience = `google.oauth.client-id`.

### 4.3. DTO mới
- `dto/request/GoogleLoginRequest.java`: `{ String idToken; }`.

### 4.4. Repository
- `UserRepository`: thêm `Optional<User> findByGoogleId(String googleId)`.

### 4.5. `AuthenticationService` — method mới `authenticateWithGoogle(GoogleLoginRequest req)`
Logic:
1. Verify `idToken` bằng `GoogleIdTokenVerifier.verify()`. Nếu invalid/hết hạn/sai `aud`
   → throw `AppException(ErrorCode.GOOGLE_TOKEN_INVALID)` (mã lỗi mới).
2. Lấy payload: `sub` (googleId), `email`, `email_verified`, `given_name`, `family_name`, `picture`.
   Nếu `email_verified == false` → từ chối (throw lỗi tương tự OTP chưa xác thực).
3. Tìm user:
   - `findByGoogleId(sub)` → nếu có, dùng luôn (đăng nhập lần sau).
   - Nếu không có, `findUserByEmail(email)`:
     - Nếu tồn tại (user đăng ký thủ công trước đó, chưa liên kết Google) → **liên kết**: set
       `googleId = sub`, nếu `avatarUrl` đang trống thì set từ `picture`, nếu `status == PENDING_VERIFICATION`
       thì chuyển `ACTIVE` (vì email đã được Google xác thực) — lưu lại.
     - Nếu không tồn tại → **tạo user mới**:
       - `password`: sinh ngẫu nhiên (UUID) rồi `passwordEncoder.encode(...)` — không cần thêm
         cột nullable, user này chỉ đăng nhập qua Google (có thể set mật khẩu thật sau qua
         "đổi mật khẩu" — không nằm trong scope hiện tại).
       - `status = ACTIVE` (bỏ qua bước OTP vì email đã được Google verify).
       - Tạo workspace mặc định + thêm membership, **tái dùng đúng logic đang có trong `register()`**
         (tách phần tạo tenant/membership ra 1 private method dùng chung `createDefaultWorkspaceFor(User)`
         để tránh lặp code).
4. Sinh `accessToken`/`refreshToken` bằng đúng 2 method hiện có (`generateToken`,
   `generateRefreshTokenAndSave`) → trả `AuthenticationResponse` giống hệt `authenticate()`.

### 4.6. `AuthController` — endpoint mới, tách biệt hoàn toàn với `/login`
```java
@PostMapping("/google")
public ResponseEntity<?> loginWithGoogle(@RequestBody GoogleLoginRequest request,
                                          HttpServletResponse response) {
    try {
        AuthenticationResponse authRes = authService.authenticateWithGoogle(request);
        CookieUtil.setAuthCookies(response, authRes);
        return ResponseEntity.ok(ApiResponse.success(Map.of(
                "userId", authRes.getUserId(),
                "authenticated", authRes.isAuthenticated()
        )));
    } catch (AppException e) { ... } // giống pattern try/catch của /login
}
```
→ Response body **giống hệt** `/login` (`{status, message, data:{userId, authenticated}}`), FE tái
dùng lại luôn `authService.getCurrentUser()` sau khi gọi để lấy full `UserDTO` — không phải sửa
`/me`.

### 4.7. `ErrorCode` — thêm mã lỗi mới (không đổi mã cũ)
```java
GOOGLE_TOKEN_INVALID(1013, "Token Google không hợp lệ hoặc đã hết hạn"),
GOOGLE_EMAIL_NOT_VERIFIED(1014, "Email Google chưa được xác thực"),
```

### 4.8. `SecurityConfig` (identity-service)
Thêm `/api/v1/auth/google` vào `PUBLIC_ENDPOINTS`.

### 4.9. `CookieUtil` — chuyển từ hardcode sang config-driven (làm ngay, không để dồn tới production)
Hiện `CookieUtil` là class `static` với `secure(false)` và `sameSite("Lax")` **hardcode cứng trong
code**. Đây là nơi duy nhất set cookie cho *toàn bộ* auth (login thường lẫn login Google, vì Google
tái dùng lại `CookieUtil`) — nếu để hardcode thì lúc lên production (chạy HTTPS) bắt buộc phải **sửa
code Java + build lại** mới bật được `Secure=true`. Để tránh việc đó, refactor 1 lần:

- Đổi `CookieUtil` từ `static` sang `@Component`, đọc 3 giá trị qua `@Value` từ properties:
  ```properties
  app.cookie.secure=${COOKIE_SECURE:false}
  app.cookie.same-site=${COOKIE_SAME_SITE:Lax}
  app.cookie.domain=${COOKIE_DOMAIN:}
  ```
- `app.cookie.domain` rỗng → không gọi `.domain(...)` trên `ResponseCookie` (giữ hành vi host-only
  cookie như hiện tại ở dev). Khi có giá trị (vd `.nexushub.com`) thì set `.domain(...)` để cookie
  dùng chung được giữa các subdomain (FE `app.nexushub.com` và gateway `api.nexushub.com`).
- `AuthController` inject `CookieUtil` qua constructor (đã dùng `@RequiredArgsConstructor` sẵn) thay
  vì gọi static method → đổi `CookieUtil.setAuthCookies(response, authRes)` thành
  `cookieUtil.setAuthCookies(response, authRes)`. Đây là thay đổi kỹ thuật nội bộ, **không đổi
  response trả về FE**.
- Giá trị mặc định (`false` / `Lax` / rỗng) giữ nguyên hành vi hiện tại ở dev — không breaking gì cả.

## 5. Backend — api-gateway

### 5.1. Whitelist path public
`apigateway/config/SecurityConfig.java`, thêm `"/api/v1/auth/google"` vào danh sách
`pathMatchers(...)` trong `publicFilterChain` (route `/api/v1/auth/**` đã tồn tại nên không cần
sửa `application.properties`).

### 5.2. CORS — chuyển sang config-driven (cùng lý do với mục 4.9)
`corsConfigurationSource()` hiện hardcode danh sách origin (`"*", "http://localhost:5173", ...`)
ngay trong code Java. Refactor sang đọc từ property, tách theo dấu phẩy:
```properties
app.cors.allowed-origins=${CORS_ALLOWED_ORIGINS:http://localhost:3000,http://localhost:5173,http://localhost:5174}
```
```java
@Value("${app.cors.allowed-origins}")
private String allowedOrigins;
...
config.setAllowedOriginPatterns(Arrays.asList(allowedOrigins.split(",")));
```
Lưu ý: bỏ `"*"` khỏi giá trị mặc định — dùng `"*"` cùng `allowCredentials(true)` (đang bật) là một
lỗ hổng bảo mật (cho phép mọi origin gửi cookie), nên khi dọn lại sẽ liệt kê rõ origin thay vì
wildcard. Khi lên production chỉ cần set `CORS_ALLOWED_ORIGINS=https://app.nexushub.com` trong env,
không sửa code.

## 6. Frontend (`frontend/web`)

### 6.1. Load Google Identity Services SDK
- Thêm script `https://accounts.google.com/gsi/client` (qua `next/script`, `strategy="afterInteractive"`)
  ở layout của route `(auth)` hoặc trực tiếp trong `login-page.tsx`.
- Thêm biến env `NEXT_PUBLIC_GOOGLE_CLIENT_ID`.

### 6.2. `auth.service.ts`
Thêm method mới, không đổi method `login()` hiện có:
```ts
async loginWithGoogle(idToken: string): Promise<User> {
  const response = await apiClient.post<BackendResponse<LoginBody>>(
    "/auth/google",
    { idToken }
  );
  if (!response.data?.data?.authenticated) {
    throw new ApiError(401, response.data?.message || "Google authentication failed");
  }
  const user = await this.getCurrentUser();
  if (!user) throw new ApiError(401, "Không lấy được thông tin người dùng");
  return user;
}
```

### 6.3. `login-page.tsx`
- Khởi tạo GIS (`window.google.accounts.id.initialize({ client_id, callback })`) trong `useEffect`.
- `handleGoogleSignIn` gọi `window.google.accounts.id.prompt()` **hoặc** render nút Google chính
  chủ (`renderButton`) thay cho nút custom hiện tại — nút custom hiện tại chỉ set text lỗi, cần thay
  bằng gọi GIS thật.
- Callback của GIS trả về `credential` (chính là ID token) → gọi
  `authService.loginWithGoogle(credential)` → `router.push(redirectUrl)`, xử lý lỗi giống nhánh
  `handleSubmit` hiện tại (set `error` state).
- Không đổi phần form email/password.

### 6.4. Kiểu dữ liệu global cho `window.google`
Thêm 1 file `types/google-identity.d.ts` (hoặc dùng `@types/google.accounts` nếu có) để tránh lỗi
TypeScript khi truy cập `window.google.accounts.id`.

## 7. Việc KHÔNG làm (giữ nguyên để tránh phá vỡ hệ thống)

- Không đổi response shape/field của `/login`, `/me`, `/refresh`, `/register`.
- Không đổi cấu trúc bảng `users` (đã có sẵn `googleId`).
- Không bật `spring-boot-starter-oauth2-client`, không thêm redirect flow qua gateway.
- Không đổi **hành vi** set cookie ở dev (`CookieUtil` đổi từ static → config-driven ở mục 4.9,
  nhưng giá trị mặc định giữ y hệt hiện tại: `Secure=false`, `SameSite=Lax`, không set domain).
  Endpoint Google tái dùng đúng `CookieUtil` này, không có logic cookie riêng.

## 8. Kiểm thử

1. **Unit/manual BE**: dùng Postman lấy 1 ID token thật (qua OAuth Playground hoặc FE test), gọi
   `POST /api/v1/auth/google` → kiểm tra cookie được set, `findByGoogleId` hoạt động đúng cho cả
   3 case: user mới, user cũ liên kết theo email, user đã có googleId.
2. Token hết hạn / `aud` sai → phải trả `401` với `GOOGLE_TOKEN_INVALID`, không tạo user.
3. Test tài khoản Google trùng email với tài khoản thủ công đã tồn tại → phải liên kết chứ không
   tạo user email trùng (tránh vi phạm unique constraint `email`).
4. **FE**: đăng nhập Google trên `http://localhost:3000/login`, xác nhận `/dashboard` load được
   `useAuthStore` có user, `/auth/me` trả đủ field như đăng nhập thường (tenant, permissions...).
5. Test luồng logout sau khi login Google → `/auth/logout` hoạt động bình thường (không phụ thuộc
   Google, chỉ revoke refresh token nội bộ).

## 9. Checklist biến môi trường cần thêm

| Biến | Nơi dùng | Mặc định dev | Ghi chú |
|---|---|---|---|
| `GOOGLE_CLIENT_ID` | `identity-service/.env` | — (bắt buộc) | verify `aud` của ID token; **giống hệt** giá trị FE |
| `NEXT_PUBLIC_GOOGLE_CLIENT_ID` | `frontend/web/.env.local` | — (bắt buộc) | init GIS SDK; client ID không phải bí mật |
| `COOKIE_SECURE` | `identity-service/.env` (đọc bởi `CookieUtil`, mục 4.9) | `false` | production (HTTPS) set `true` |
| `COOKIE_SAME_SITE` | `identity-service/.env` | `Lax` | production nếu FE/API khác top-level domain thì cần `None` (+ `COOKIE_SECURE=true` bắt buộc đi kèm) |
| `COOKIE_DOMAIN` | `identity-service/.env` | *(rỗng)* | production set `.nexushub.com` nếu FE/API dùng subdomain khác nhau, để chia sẻ cookie |
| `CORS_ALLOWED_ORIGINS` | `api-gateway/.env` (mục 5.2) | `http://localhost:3000,http://localhost:5173,http://localhost:5174` | production set thành domain FE thật, phân tách bằng dấu phẩy |

## 10. Danh sách file sẽ tạo/sửa

**Backend (identity-service)**
- `pom.xml` — thêm dependency `google-api-client`
- `src/main/resources/application.properties` — thêm `google.oauth.client-id`
- `.../dto/request/GoogleLoginRequest.java` — mới
- `.../repository/UserRepository.java` — thêm `findByGoogleId`
- `.../service/AuthenticationService.java` — thêm `authenticateWithGoogle`, refactor phần tạo
  workspace mặc định thành method dùng chung
- `.../controller/AuthController.java` — thêm endpoint `POST /google`
- `.../exception/ErrorCode.java` — thêm 2 mã lỗi mới
- `.../config/SecurityConfig.java` — thêm path public mới
- `.../util/CookieUtil.java` — chuyển static → `@Component` config-driven (mục 4.9)
- `.env` — thêm `GOOGLE_CLIENT_ID`, `COOKIE_SECURE`, `COOKIE_SAME_SITE`, `COOKIE_DOMAIN`

**Backend (api-gateway)**
- `.../config/SecurityConfig.java` — thêm path public mới vào `publicFilterChain` + CORS
  config-driven (mục 5.2)
- `src/main/resources/application.properties` — thêm `app.cors.allowed-origins`
- `.env` — thêm `CORS_ALLOWED_ORIGINS`

**Frontend (web)**
- `src/services/auth.service.ts` — thêm `loginWithGoogle`
- `src/features/auth/login-page.tsx` — tích hợp GIS thật thay nút placeholder
- `src/types/google-identity.d.ts` — mới (type cho `window.google`)
- `.env.local` — thêm `NEXT_PUBLIC_GOOGLE_CLIENT_ID`

## 11. Tóm tắt: khi lên production chỉ cần đổi gì?

Sau khi hoàn thành kế hoạch này, **toàn bộ khác biệt dev → production nằm ở biến môi trường**,
không có file code Java/TS nào cần sửa lại:

1. Google Cloud Console (UI, không phải code): thêm domain FE production vào **cùng 1** OAuth
   Client ID đang dùng ở dev.
2. `identity-service` production env: set `COOKIE_SECURE=true`, `COOKIE_SAME_SITE=None` (nếu FE và
   API khác domain gốc) hoặc giữ `Lax` (nếu cùng domain gốc dạng subdomain), `COOKIE_DOMAIN=.your-domain.com`
   (nếu cần chia sẻ cookie giữa subdomain). `GOOGLE_CLIENT_ID` giữ nguyên giá trị như dev.
3. `api-gateway` production env: set `CORS_ALLOWED_ORIGINS=https://app.your-domain.com`.
4. `frontend/web` production env: `NEXT_PUBLIC_GOOGLE_CLIENT_ID` giữ nguyên giá trị như dev.

Không cần build lại logic, không cần đổi endpoint, không cần đổi flow OAuth. Đây là lý do nên làm
mục 4.9 và 5.2 (config hoá `CookieUtil`/CORS) **ngay trong lần triển khai này**, thay vì để nợ kỹ
thuật rồi phải sửa code khi deploy thật.
