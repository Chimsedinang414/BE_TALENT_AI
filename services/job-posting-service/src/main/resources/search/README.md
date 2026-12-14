# Từ điển nghề nghiệp IT/software

`job-synonyms.txt` là bộ quy tắc từ đồng nghĩa Việt–Anh cho tên nghề IT/software,
dùng cú pháp equivalent synonyms của Elasticsearch: mỗi dòng là một nhóm tên
tương đương, phân cách bằng dấu phẩy. Dòng bắt đầu bằng `#` là chú thích.

## Phạm vi và chuẩn hóa

- Bao gồm phát triển phần mềm, web/mobile/game/embedded, kiểm thử, DevOps/platform,
  kiến trúc, dữ liệu/AI, bảo mật ứng dụng, phân tích và quản lý phát triển phần mềm.
- Alias dùng chữ thường, không dấu, đổi `đ` thành `d`, tương ứng với
  `JobSearchText.fold()`. Văn bản hiển thị cho người dùng vẫn giữ nguyên dấu.
- Chỉ gộp các cách gọi cùng một nghề. Không gộp ngành rộng với nghề cụ thể, tên
  kỹ năng với chức danh, hoặc cấp bậc với nghề: `it`, `cntt`, `java`, `junior`,
  `senior` không phải alias đứng riêng trong bộ này.
- Không gộp frontend/backend/fullstack, developer/architect, QA/QC, manual/automation,
  data analyst/data engineer/data scientist hay DevOps/SRE thành một nhóm.
- Tránh viết tắt thiếu ngữ cảnh như `dev`, `se`, `ba`, `pm`, `qa`, `qc`, `sa`.
  Các dạng rõ hơn như `software qa engineer` được giữ lại.
- Đây là bộ khởi đầu được biên soạn cho tìm kiếm tin tuyển dụng, không phải danh
  mục nghề nghiệp đầy đủ hoặc ánh xạ sang `categoryId`.

Ví dụ kỳ vọng sau khi tích hợp:

| Người dùng nhập | Có thể khớp chức danh |
|---|---|
| `lập trình viên frontend` | `frontend developer`, `front-end developer` |
| `lập trình viên Java` | `Java Developer` |
| `kỹ sư học máy` | `Machine Learning Engineer`, `ML Engineer` |
| `kỹ sư kiểm thử tự động` | `Test Automation Engineer` |

## Trạng thái tích hợp

File này là tài nguyên dữ liệu; chưa có code đọc/nạp nó vào Elasticsearch.
Query hiện tại chưa áp dụng các synonym này. Không cần chạy migration database
hoặc thay đổi index chỉ để thêm file vào repository.

Khi tích hợp tìm kiếm:

1. Nạp các quy tắc vào synonym set của Elasticsearch hoặc mount thành file mà
   Elasticsearch đọc được. Tài nguyên nằm trong JAR không tự trở thành file trên
   Elasticsearch node.
2. Dùng `synonym_graph` trong search analyzer. Cấu hình tokenizer `standard` và
   chuẩn hóa chữ thường phù hợp với các trường `searchTitle`, `searchDescription`,
   `searchSkills` đang lưu dữ liệu đã qua `JobSearchText.fold()`.
3. Giữ nhánh tìm literal và fuzzy hiện tại; bổ sung nhánh tìm synonym. Không giả
   định fuzzy tự sửa lỗi chính tả cho các token được synonym mở rộng. Giữ nguyên
   các điều kiện trạng thái, quyền hiển thị, địa điểm và phân trang.
4. Kiểm tra cấu hình analyzer trên index đích trước khi chuyển ứng dụng sang dùng
   nó. Chỉ có file từ điển hoặc mapping `text` chưa chứng minh synonym hoạt động.
5. Kiểm thử bằng `_analyze` và API: tên Việt có/không dấu, tên Anh, cụm nhiều từ,
   biến thể dấu gạch nối và trường hợp không được mở rộng sang nghề khác.

Từ điển này chỉ gồm tên nghề. Các kỹ năng có ký hiệu như `C++`, `C#`, `.NET` cần
quy tắc riêng phù hợp với nhánh tìm literal hiện có.

## Bổ sung alias

Thêm alias vào nhóm đã có nếu cùng nghĩa; tạo nhóm mới cho nghề mới. Giữ alias
không dấu và không lặp lại giữa các nhóm. Giữ chú thích UTF-8 có dấu bình thường.
Các biến thể khác dấu gạch nối có thể tạo cùng token sau `standard` tokenizer;
cần kiểm tra kết quả `_analyze` khi tích hợp.

Tham khảo:

- [Synonym graph token filter](https://www.elastic.co/guide/en/elasticsearch/reference/8.12/analysis-synonym-graph-tokenfilter.html)
- [Match query: fuzziness và synonyms](https://www.elastic.co/guide/en/elasticsearch/reference/8.12/query-dsl-match-query.html)
