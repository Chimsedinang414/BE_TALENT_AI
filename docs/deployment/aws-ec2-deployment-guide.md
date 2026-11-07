# Hướng Dẫn Chi Tiết Triển Khai Hệ Thống TalentAI Lên AWS EC2

Tài liệu này hướng dẫn từng bước từ việc tạo máy chủ trên AWS, cài đặt môi trường Docker, cấu hình bảo mật, đến khởi chạy toàn bộ 9 microservices của dự án Search Job / TalentAI.

---

## 📌 Tổng Quan Kiến Trúc Khi Triển Khai

```
Internet (Users / Frontend Web)
       │
       ▼ (Port 80 / 443 / 3000)
┌────────────────────────────────────────────────────────┐
│                   AWS EC2 INSTANCE                     │
│                                                        │
│  ┌──────────────────────────────────────────────────┐  │
│  │       API Gateway (Node.js - Port 3000)          │  │
│  └───────────────────────┬──────────────────────────┘  │
│                          │ (Docker Network nội bộ)     │
│  ┌───────────────────────┴──────────────────────────┐  │
│  │ 8 Spring Boot Services (Java 21)                 │  │
│  │ • Auth (3001)         • Profile (3002)           │  │
│  │ • Company (3003)      • Jobs (3004)              │  │
│  │ • Application (3005)  • Notification (3007)      │  │
│  │ • Payment (3008)      • Subscription (3009)      │  │
│  └───────────────────────┬──────────────────────────┘  │
│                          │                             │
│  ┌───────────────────────┴──────────────────────────┐  │
│  │ Local Containers: Redis, Kafka, Elasticsearch    │  │
│  └──────────────────────────────────────────────────┘  │
└──────────────────────────┬─────────────────────────────┘
                           │ (Kết nối SSL an toàn)
            ┌──────────────┴──────────────┐
            ▼                             ▼
┌────────────────────────┐   ┌────────────────────────┐
│    Neon PostgreSQL     │   │     MongoDB Atlas      │
│  (6 schemas dữ liệu)   │   │(Profiles & Notification│
└────────────────────────┘   └────────────────────────┘
```

---

## Bước 1: Khởi Tạo Máy Chủ AWS EC2

### 1.1. Lựa chọn cấu hình Instance
1. Đăng nhập vào [AWS Management Console](https://aws.amazon.com/console/) → Vào dịch vụ **EC2** → Nhấn **Launch Instance**.
2. **Name:** `talentai-backend-prod`
3. **OS (AMI):** Chọn **Ubuntu Server 24.04 LTS (HVM)**, Architecture: **64-bit (x86)**.
4. **Instance Type (Rất quan trọng):**
   - **Khuyến nghị tiết kiệm:** `t3a.large` (2 vCPU, 8 GB RAM) — chi phí khoảng ~$27/tháng.
   - **Khuyến nghị tối ưu:** `t3.xlarge` (4 vCPU, 16 GB RAM) — nếu muốn hệ thống chạy dư giả và build trực tiếp nhanh hơn (~$60/tháng).
5. **Key Pair (SSH):**
   - Nhấn **Create new key pair**, đặt tên `talentai-ec2-key`, chọn loại `.pem`.
   - Tải file `.pem` về máy và lưu vào nơi an toàn (ví dụ: `C:\Users\<User>\.ssh\talentai-ec2-key.pem`).
6. **Storage (Ổ cứng):**
   - Chọn **35 GiB** đến **40 GiB** loại **gp3** (General Purpose SSD) để đủ chỗ cho Docker images và build cache.

---

### 1.2. Cấu hình Security Group (Tường lửa)
Tại mục **Network settings**, cấu hình các Inbound Rules như sau:

| Type | Port Range | Source | Mục đích |
|---|---|---|---|
| **SSH** | `22` | **My IP** | Chỉ cho phép máy tính của bạn SSH vào server |
| **HTTP** | `80` | `0.0.0.0/0` | Cho phép Web / Certbot SSL truy cập |
| **HTTPS** | `443` | `0.0.0.0/0` | Truy cập an toàn qua SSL |
| **Custom TCP** | `3000` | `0.0.0.0/0` | Cổng API Gateway (cho Frontend kết nối) |

> ⚠️ **BẢO MẬT TUYỆT ĐỐI:** **KHÔNG** mở các cổng `3001-3009`, `5432`, `27017`, `9092`, `6379`, `9200` ra ngoài Internet. Toàn bộ các service này sẽ giao tiếp bảo mật với nhau thông qua mạng ảo nội bộ của Docker (`searchjob-network`).

Nhấn **Launch Instance** và chờ 1-2 phút để máy chủ khởi động. Ghi lại **Public IPv4 address** của máy chủ (ví dụ: `54.254.120.85`).

---

## Bước 2: Kết Nối SSH & Cài Đặt Môi Trường Trên EC2

### 2.1. Kết nối vào EC2 qua Terminal
Mở PowerShell trên máy Windows:
```powershell
# Phân quyền cho file key (nếu cần trên Windows/Linux)
ssh -i "C:\path\to\talentai-ec2-key.pem" ubuntu@<PUBLIC-IP-CỦA-EC2>
```

---

### 2.2. Tạo bộ nhớ ảo SWAP (Bắt buộc để chống tràn RAM)
Tạo 4GB SWAP giúp server không bị tắt tiến trình (Out of Memory - OOM) khi tải nặng hoặc lúc build dự án:
```bash
sudo fallocate -l 4G /swapfile
sudo chmod 600 /swapfile
sudo mkswap /swapfile
sudo swapon /swapfile
echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab

# Kiểm tra bộ nhớ
free -h
```

---

### 2.3. Cài đặt Docker Engine & Docker Compose mới nhất
Chạy lần lượt các lệnh sau trên Ubuntu:
```bash
# 1. Cập nhật hệ thống
sudo apt update && sudo apt upgrade -y

# 2. Cài các gói phụ trợ
sudo apt install -y ca-certificates curl gnupg lsb-release git

# 3. Thêm GPG key chính thức của Docker
sudo install -m 0755 -d /etc/apt/keyrings
curl -fsSL https://download.docker.com/linux/ubuntu/gpg | sudo gpg --dearmor -o /etc/apt/keyrings/docker.gpg
sudo chmod a+r /etc/apt/keyrings/docker.gpg

# 4. Thêm Docker Repository
echo \
  "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.gpg] https://download.docker.com/linux/ubuntu \
  $(lsb_release -cs) stable" | sudo tee /etc/apt/sources.list.d/docker.list > /dev/null

# 5. Cài đặt Docker và Docker Compose Plugin
sudo apt update
sudo apt install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin

# 6. Cho phép tài khoản ubuntu chạy docker không cần sudo
sudo usermod -aG docker $USER
newgrp docker

# Kiểm tra phiên bản
docker --version
docker compose version
```

---

## Bước 3: Đưa Mã Nguồn & Cấu Hình Biến Môi Trường Lên EC2

### 3.1. Kéo mã nguồn từ Git về máy chủ
```bash
cd ~
git clone <URL_GIT_REPOSITORY_CỦA_BẠN> talentai-backend
cd talentai-backend
git checkout feature/subscription-service
```

---

### 3.2. Cấu hình file `.env` trên EC2
Tạo file `.env` trên server:
```bash
nano .env
```
Dán toàn bộ nội dung từ file `.env` local của bạn vào. **Chỉ cần chỉnh sửa 2 dòng sau:**
```env
# Đổi FRONTEND_URL thành URL Frontend thật hoặc domain/IP của bạn
FRONTEND_URL=http://<PUBLIC-IP-CỦA-EC2>:3000,http://localhost:3000

# Đổi môi trường sang production và giảm log để tiết kiệm ổ cứng
NODE_ENV=production
LOG_LEVEL=info
```
*(Lưu lại bằng cách nhấn `Ctrl + O` → `Enter`, sau đó thoát bằng `Ctrl + X`)*.

---

## Bước 4: Khởi Chạy Toàn Bộ Hệ Thống

### 4.1. Khởi động hạ tầng phụ trợ (Infra)
Khởi chạy Redis, Kafka, Elasticsearch, Jaeger:
```bash
docker compose -f docker-compose.infra.yml up -d redis kafka elasticsearch jaeger
```
*Chờ khoảng 30 giây để Kafka và Elasticsearch sẵn sàng.*

---

### 4.2. Build và khởi động 9 Application Services
Khởi chạy toàn bộ các Spring Boot services và API Gateway:
```bash
docker compose up -d --build
```
*(Lần build đầu tiên Docker sẽ tải các base image và build các service. Nhờ cấu hình SWAP 4GB, quá trình này sẽ diễn ra an toàn mà không sợ đứng máy).*

---

### 4.3. Kiểm tra trạng thái hoạt động
Sau khi lệnh chạy xong, kiểm tra trạng thái tất cả các container:
```bash
# Xem danh sách container và healthcheck
docker compose ps

# Xem tài nguyên CPU và RAM thực tế tiêu thụ
docker stats --no-stream
```
*Kết quả sẽ hiển thị 8 service Java, mỗi service chỉ tiêu tốn ~180MB - 240MB RAM nhờ cấu hình JVM G1GC mà ta đã tối ưu.*

---

## Bước 5: Kiểm Tra Kết Nối Thực Tế Từ Bên Ngoài

Từ trình duyệt hoặc máy tính cá nhân của bạn, hãy kiểm tra các đường dẫn sau:

1. **Kiểm tra API Gateway:**
   ```
   http://<PUBLIC-IP-CỦA-EC2>:3000/health
   ```
   *(Kết quả trả về: `{"status":"ok"}`)*

2. **Kiểm tra Swagger UI tài liệu API (ví dụ Auth Service hoặc Notification Service qua IP):**
   ```
   http://<PUBLIC-IP-CỦA-EC2>:3001/swagger-ui.html   (Auth Service)
   http://<PUBLIC-IP-CỦA-EC2>:3007/swagger-ui.html   (Notification Service)
   ```

---

## Bước 6 (Khuyến nghị nâng cao): Cấu hình Nginx Reverse Proxy & SSL (HTTPS Miễn Phí)

Nếu bạn có một tên miền (domain) trỏ về IP của EC2, bạn có thể cài thêm Nginx để mở HTTPS miễn phí:

```bash
sudo apt install -y nginx certbot python3-certbot-nginx
```

Tạo file cấu hình Nginx:
```bash
sudo nano /etc/nginx/sites-available/talentai.conf
```
Nội dung:
```nginx
server {
    listen 80;
    server_name api.yourdomain.com; # Thay bằng domain của bạn

    client_max_body_size 10M;

    location / {
        proxy_pass http://localhost:3000;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }
}
```
Kích hoạt và cài chứng chỉ SSL tự động:
```bash
sudo ln -s /etc/nginx/sites-available/talentai.conf /etc/nginx/sites-enabled/
sudo nginx -t
sudo systemctl restart nginx

# Tự động cấp SSL Let's Encrypt miễn phí
sudo certbot --nginx -d api.yourdomain.com
```

---

## 💡 Các Lệnh Vận Hành Thường Dùng Khi Bảo Trì

```bash
# 1. Xem log của một service cụ thể (vd: auth-service hoặc notification-service)
docker logs -f searchjob-auth
docker logs -f searchjob-ntf

# 2. Cập nhật code mới nhất từ git và deploy lại nhanh
git pull origin feature/subscription-service
docker compose up -d --build <tên-service-thay-đổi>

# 3. Khởi động lại toàn bộ stack
docker compose restart

# 4. Tạm dừng để tiết kiệm chi phí
docker compose down
```

