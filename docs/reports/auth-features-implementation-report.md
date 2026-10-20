# BÁO CÁO TRIỂN KHAI TÍNH NĂNG AUTH SERVICE
**Dự án:** Talent AI Platform — Microservices  
**Dịch vụ:** `auth-service` (Spring Boot 3.5.16, Java 21)  
**Công cụ Build:** Maven (Multi-stage Docker)  
**Thời gian hoàn thành:** 19/10/2026  
**Trạng thái:** Hoàn thành & Passed 100% Tests (26/26)

---

## 1. Tổng Quan Nhiệm Vụ (Executive Summary)

Yêu cầu triển khai 2 nhóm tính năng trọng tâm cho `auth-service`:
1. **Quản lý mật khẩu:**
   - Thay đổi mật khẩu khi đã đăng nhập (`/change-password`).
   - Quên mật khẩu gửi yêu cầu cấp mã reset (`/forgot-password`).
   - Đặt lại mật khẩu mới thông qua mã reset (`/reset-password`).
2. **Đăng nhập mạng xã hội bên thứ 3 (OAuth2 Social Login):**
   - Đăng nhập / Tự động đăng ký tài khoản qua **Google** (Google ID Token).
   - Đăng nhập / Tự động đăng ký tài khoản qua **Facebook** (Facebook Access Token).
   - Liên kết tự động với tài khoản hiện có nếu trùng email.

---

## 2. Kiến Trúc Giải Pháp (Architecture & Design)

### 2.1. Social Login theo mô hình Token Exchange

Hệ thống áp dụng mô hình **Token Exchange** tối ưu cho kiến trúc Web SPA / Mobile App decoupled:

```mermaid
sequenceDiagram
    autonumber
    actor Client as Người dùng / Frontend
    participant GoogleFB as Google / Facebook OAuth2
    participant AuthAPI as Auth Controller (/social-login)
    participant Verifier as SocialTokenVerifier (Strategy)
    participant DB as Postgres (auth schema)
    participant JWT as JwtTokenProvider

    Client->>GoogleFB: Đăng nhập SDK Google/Facebook
    GoogleFB-->>Client: Trả về ID Token / Access Token
    Client->>AuthAPI: POST /api/v1/auth/social-login (provider, token)
    AuthAPI->>Verifier: verify(token)
    Verifier->>GoogleFB: Gọi tokeninfo / Graph API xác thực
    GoogleFB-->>Verifier: Trả thông tin định danh (sub/id, email, name, avatar)
    Verifier-->>AuthAPI: Trả về SocialUserProfile chuẩn hóa
    AuthAPI->>DB: Kiểm tra SocialAccount & User
    alt Tài khoản mới
        AuthAPI->>DB: Tạo User (Role=CANDIDATE) & SocialAccount
    else Email đã tồn tại
        AuthAPI->>DB: Liên kết SocialAccount vào User hiện có
    end
    AuthAPI->>JWT: Tạo Access Token (15m) + Refresh Token (7d)
    AuthAPI-->>Client: Trả AuthResponse (User Profile + Tokens)
```

### 2.2. Quy trình Quên & Đặt lại mật khẩu an toàn

```mermaid
sequenceDiagram
    autonumber
    actor User as Người dùng
    participant AuthAPI as Auth Controller
    participant PwdService as PasswordService
    participant DB as Postgres (auth schema)

    Note over User, DB: 1. Quên mật khẩu
    User->>AuthAPI: POST /forgot-password (email)
    AuthAPI->>PwdService: requestPasswordReset(email)
    PwdService->>DB: Tìm User theo email
    PwdService->>PwdService: Sinh mã 32-byte SecureRandom hex & Hash SHA-256
    PwdService->>DB: Lưu PasswordResetToken (hash, expires_at=15m)
    AuthAPI-->>User: 200 OK (Generic response chống User Enumeration)

    Note over User, DB: 2. Đặt lại mật khẩu
    User->>AuthAPI: POST /reset-password (token, newPassword)
    AuthAPI->>PwdService: resetPassword(token, newPassword)
    PwdService->>DB: Tìm token theo SHA-256 hash
    PwdService->>PwdService: Kiểm tra expiry & used_at
    PwdService->>DB: Cập nhật used_at = now() & password_hash = BCrypt(new)
    PwdService->>DB: Thu hồi toàn bộ Refresh Tokens của User
    AuthAPI-->>User: 200 OK (Thành công, yêu cầu đăng nhập lại)
```

---

## 3. Chi Tiết Thay Đổi Cơ Sở Dữ Liệu (Data Model)

### 3.1. Bảng mới: `auth.password_reset_tokens`
Lưu trữ token đặt lại mật khẩu dưới dạng **băm SHA-256** (ngay cả khi DB bị dump cũng không lộ token hợp lệ):
```sql
CREATE TABLE auth.password_reset_tokens (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    token_hash  VARCHAR(64) NOT NULL UNIQUE,
    expires_at  TIMESTAMPTZ NOT NULL,
    used_at     TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_password_reset_token_hash ON auth.password_reset_tokens(token_hash);
CREATE INDEX idx_password_reset_user_id ON auth.password_reset_tokens(user_id);
```

### 3.2. Bảng mới: `auth.social_accounts`
Lưu quan hệ giữa người dùng nội bộ và tài khoản OAuth2 của bên thứ ba:
```sql
CREATE TABLE auth.social_accounts (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id           UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    provider          VARCHAR(50) NOT NULL, -- 'GOOGLE' | 'FACEBOOK'
    provider_user_id  VARCHAR(255) NOT NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uk_social_provider_user UNIQUE (provider, provider_user_id)
);
CREATE INDEX idx_social_accounts_user_id ON auth.social_accounts(user_id);
```

### 3.3. Cập nhật bảng `auth.users`
- Cột `password_hash`: Chuyển sang cho phép `NULL` (hỗ trợ tài khoản đăng ký thuần túy qua Google/Facebook chưa tạo mật khẩu cục bộ).
- Cột `avatar_url`: Bổ sung `VARCHAR(500)` để lưu ảnh đại diện đồng bộ từ mạng xã hội.

---

## 4. Chi Tiết API Endpoints Mới

| Method | Endpoint | Xác thực | Mô tả |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/auth/change-password` | **JWT Bearer** | Đổi mật khẩu cá nhân, hủy mọi session cũ |
| `POST` | `/api/v1/auth/forgot-password` | Public | Yêu cầu mã đặt lại mật khẩu |
| `POST` | `/api/v1/auth/reset-password` | Public | Đặt mật khẩu mới với mã reset token |
| `POST` | `/api/v1/auth/social-login` | Public | Đăng nhập/Đăng ký bằng Google hoặc Facebook |

### 4.1. Thay đổi mật khẩu (`POST /api/v1/auth/change-password`)
**Headers:** `Authorization: Bearer <access_token>`  
**Request:**
```json
{
  "currentPassword": "OldPassword123",
  "newPassword": "NewPassword456",
  "confirmPassword": "NewPassword456"
}
```
**Response (200 OK):**
```json
{
  "success": true,
  "message": "Password changed successfully. Please log in with your new password."
}
```

### 4.2. Quên mật khẩu (`POST /api/v1/auth/forgot-password`)
**Request:**
```json
{
  "email": "user@example.com"
}
```
**Response (200 OK):**
```json
{
  "success": true,
  "message": "If an account exists with that email, password reset instructions have been sent.",
  "resetToken": "0123456789abcdef0123456789abcdef..." 
}
```
*(Trong môi trường dev/test, trường `resetToken` được trả về để dễ dàng kiểm thử ngay).*

### 4.3. Đặt lại mật khẩu (`POST /api/v1/auth/reset-password`)
**Request:**
```json
{
  "token": "0123456789abcdef0123456789abcdef...",
  "newPassword": "BrandNewPassword123",
  "confirmPassword": "BrandNewPassword123"
}
```
**Response (200 OK):**
```json
{
  "success": true,
  "message": "Password has been reset successfully. Please log in with your new password."
}
```

### 4.4. Đăng nhập mạng xã hội (`POST /api/v1/auth/social-login`)
**Request (Google):**
```json
{
  "provider": "GOOGLE",
  "token": "eyJhbGciOiJSUzI1NiIsImtpZCI6...",
  "role": "CANDIDATE"
}
```
**Response (200 OK):**
```json
{
  "success": true,
  "data": {
    "user": {
      "id": "c1f7b8a3-...",
      "email": "developer@gmail.com",
      "displayName": "Anh Quân",
      "avatarUrl": "https://lh3.googleusercontent.com/...",
      "status": "ACTIVE",
      "emailVerified": true,
      "roles": ["CANDIDATE"],
      "permissions": ["job_post:read", "application:create", "application:read", "profile:read", "profile:update"]
    },
    "tokens": {
      "accessToken": "eyJhbGciOiJIUzI1NiIs...",
      "refreshToken": "eyJhbGciOiJIUzI1NiIs...",
      "tokenType": "Bearer",
      "expiresInSeconds": 900
    }
  }
}
```

---

## 5. Danh Sách Code Files Đã Tạo & Cập Nhật

```text
services/auth-service/src/
├── main/java/com/searchjob/auth/
│   ├── config/
│   │   └── HttpClientConfig.java             [MỚI: Cấu hình RestTemplate timeout 5s]
│   ├── controller/
│   │   └── AuthController.java               [CẬP NHẬT: 4 endpoints mới]
│   ├── dto/
│   │   ├── request/
│   │   │   ├── ChangePasswordRequest.java    [MỚI]
│   │   │   ├── ForgotPasswordRequest.java    [MỚI]
│   │   │   ├── ResetPasswordRequest.java     [MỚI]
│   │   └── response/
│   │       ├── SocialUserProfile.java        [MỚI]
│   │       └── UserResponse.java             [CẬP NHẬT: avatarUrl]
│   ├── entity/
│   │   ├── AuthProvider.java                 [MỚI: LOCAL, GOOGLE, FACEBOOK]
│   │   ├── PasswordResetToken.java           [MỚI: Lưu hash token & hạn dùng]
│   │   ├── SocialAccount.java                [MỚI: Liên kết tài khoản thứ 3]
│   │   └── User.java                         [CẬP NHẬT: null password, avatarUrl]
│   ├── exception/
│   │   ├── InvalidPasswordException.java     [MỚI]
│   │   ├── PasswordResetTokenInvalidException.java [MỚI]
│   │   └── SocialAuthException.java          [MỚI]
│   ├── repository/
│   │   ├── PasswordResetTokenRepository.java [MỚI]
│   │   └── SocialAccountRepository.java      [MỚI]
│   ├── security/
│   │   └── SecurityConfig.java               [CẬP NHẬT: permitAll các public routes]
│   └── service/
│       ├── AuthService.java                  [CẬP NHẬT: expose issueTokens, login guard]
│       ├── PasswordService.java              [MỚI: Đổi & quên mật khẩu]
│       ├── SocialAuthService.java            [MỚI: Xử lý logic đăng nhập Google/FB]
│       └── social/
│           ├── SocialTokenVerifier.java      [MỚI: Strategy Interface]
│           ├── GoogleTokenVerifier.java      [MỚI: Verify Google Tokeninfo]
│           └── FacebookTokenVerifier.java    [MỚI: Verify Facebook Graph API]
└── test/java/com/searchjob/auth/
    ├── service/
    │   ├── AuthServiceTest.java              (5 tests)
    │   ├── PasswordServiceTest.java          [MỚI: 7 tests]
    │   ├── SocialAuthServiceTest.java        [MỚI: 4 tests]
    │   └── social/
    │       ├── GoogleTokenVerifierTest.java  [MỚI: 3 tests]
    │       └── FacebookTokenVerifierTest.java[MỚI: 4 tests]
    └── security/jwt/
        └── JwtTokenProviderTest.java         (3 tests)
```

---

## 6. Kết Quả Kiểm Thử (Unit & Integration Tests)

Toàn bộ **26 test cases** thực hiện kiểm thử tự động với Mockito & JUnit 5:

```text
-------------------------------------------------------
 T E S T S
-------------------------------------------------------
Running com.searchjob.auth.security.jwt.JwtTokenProviderTest
Tests run: 3, Failures: 0, Errors: 0, Skipped: 0

Running com.searchjob.auth.service.AuthServiceTest
Tests run: 5, Failures: 0, Errors: 0, Skipped: 0

Running com.searchjob.auth.service.PasswordServiceTest
Tests run: 7, Failures: 0, Errors: 0, Skipped: 0

Running com.searchjob.auth.service.social.FacebookTokenVerifierTest
Tests run: 4, Failures: 0, Errors: 0, Skipped: 0

Running com.searchjob.auth.service.social.GoogleTokenVerifierTest
Tests run: 3, Failures: 0, Errors: 0, Skipped: 0

Running com.searchjob.auth.service.SocialAuthServiceTest
Tests run: 4, Failures: 0, Errors: 0, Skipped: 0

Results:
Tests run: 26, Failures: 0, Errors: 0, Skipped: 0
[INFO] ------------------------------------------------------------------------
[INFO] BUILD SUCCESS
[INFO] ------------------------------------------------------------------------
```
