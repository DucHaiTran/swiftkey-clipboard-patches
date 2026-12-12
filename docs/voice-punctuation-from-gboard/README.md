# Đọc dấu câu, cụm từ tự thêm, "xóa từ" cho giọng nói — chuyển từ repo GboardSamsung sang SwiftKey

Tài liệu này mô tả tính năng đã làm xong và chạy đúng trên Gboard (repo `GboardSamsung`, commit `cb63615` + `477f727`).
Mục tiêu: làm **y hệt hành vi** cho voice typing của SwiftKey trong repo này.

## Làm gì trước tiên

1. Đọc 3 file Java thuần (không phụ thuộc Gboard, chỉ dùng `java.*`) trong `reference/`:
   - `VoicePunctuationRules.java` — bảng cụm từ → dấu, mặc định, lưu/đọc, phân loại dấu.
   - `VoicePunctuationTransformer.java` — biến một câu nhận dạng (hypothesis) thành văn bản đã có dấu, xóa từ, viết hoa, khoảng trắng.
   - `VoicePunctuationTransformerTest.java` — 16 test JUnit 4, đều pass.
2. **Chép nguyên 2 lớp đầu vào** `extensions/swiftkey/src/main/java/app/morphe/extension/swiftkey/`, chỉ đổi `package` thành `app.morphe.extension.swiftkey`. Chép test vào `extensions/swiftkey/src/test/java/app/morphe/extension/swiftkey/` và chạy cho pass.
3. Thay logic cũ chỉ biết "chấm"/"phẩy" (`SpokenPunctuation`, `PauseMarks`) bằng transformer này, nối vào `PunctuationGate` (chỗ đã có cơ chế chờ khoảng dừng). Giữ các điều SwiftKey cũ đã làm đúng mà transformer chưa có, ví dụ "3 phẩy 5", "google chấm com" viết liền (xem test `SpokenPunctuationTest`). Nếu giữ thì thêm vào transformer như một ngoại lệ, đừng chạy song song 2 bộ chuyển.
4. Phần riêng cho SwiftKey phải tự làm: chỗ hook kết quả nhận dạng, cách "đẩy lại" kết quả đã sửa, xóa văn bản đã commit, màn hình cài đặt.

## Hành vi cần có (đặc tả)

### 1. Cụm từ → dấu, chỉ đổi sau khoảng dừng
- Cụm từ đọc (vd "chấm") chỉ thành dấu khi nó **nằm cuối câu đang nhận dạng và người nói ngừng** một khoảng (mặc định **0,5 s**, chỉnh được **0,25–2 s, bước 0,25**). Nếu có từ mới tới trước khi hết thời gian thì không đổi ("chấm điểm" vẫn là chữ).
- Khi đã xác nhận, cụm từ đó **giữ nguyên là dấu** dù recognizer gửi tiếp các câu dài hơn. Nhận diện "cùng một chỗ" bằng khóa `vị_trí_từ:cụm_từ_chuẩn_hóa:từ_đứng_trước` (hàm `key()`). Tập khóa đã xác nhận (`CONFIRMED`, tối đa 400) **xóa khi bắt đầu lượt nói mới** (sau kết quả final + không còn composing) và khi đóng bàn phím.
- Nhiều cụm liền nhau ở cuối ("hai chấm xuống dòng") được xác nhận cùng lúc (`trailingKeys()`).
- So khớp: chuẩn hóa NFC + chữ thường + gộp khoảng trắng; ưu tiên cụm dài nhất ("chấm hỏi" thắng "chấm").

### 2. Bảng mặc định (thứ tự hiển thị)
| Cụm từ | Dấu | | Cụm từ | Dấu |
|---|---|---|---|---|
| dấu chấm phẩy | ; | | mở ngoặc | ( |
| dấu chấm hỏi | ? | | đóng ngoặc | ) |
| dấu chấm than | ! | | gạch ngang | - |
| dấu hỏi chấm | ? | | xóa từ | ⌫ (lệnh) |
| dấu hai chấm | : | | xoá từ | ⌫ (lệnh) |
| dấu ba chấm | … | | dấu cách | " " |
| chấm phẩy / chấm hỏi / hỏi chấm / chấm than / hai chấm / ba chấm | ; ? ? ! : … | | khoảng trắng | " " |
| dấu chấm / dấu phẩy | . , | | xuống dòng | \n |
| chấm / phẩy / cách | . , " " | | | |

### 3. Khoảng trắng quanh dấu (`Kind`)
- **CLOSING** `.,;:?!…)]}»”%`: bỏ khoảng trắng trước, thêm **đúng 1 dấu cách sau**, bỏ khoảng trắng thừa sau. "xin chào chấm" → "Xin chào. "
- **OPENING** `([{«“`: giữ cách trước, dính vào từ sau.
- **NEWLINE** (`\n`): bỏ cách trước và sau → "Danh sách:\n". **Dòng mới không bắt đầu bằng dấu cách**: nếu recognizer/bàn phím vẫn chèn cách ở đầu dòng sau khi đã commit thì xóa cách đó (Gboard: `trimSpaceAfterLineBreak`, chạy khi selection cập nhật và không còn composing).
- **SPACE**: bỏ cách trước, chèn 1 cách.
- **OTHER** (vd `-`, `/`, dấu người dùng tự đặt): giữ như một từ với khoảng trắng như lúc nói.
- **DELETE_WORD** (dấu đặc biệt `⌫` = U+232B): lệnh xóa, xem mục 5.
- Nếu văn bản trước con trỏ rỗng hoặc kết thúc bằng khoảng trắng thì bỏ khoảng trắng đầu câu nhận dạng.

### 4. Tự viết hoa (bật/tắt riêng, mặc định bật)
Viết hoa chữ cái đầu **của một từ** khi trước nó (bỏ qua cách và dấu mở ngoặc) là: đầu ô nhập, `\n`, hoặc `.?!…` có dấu cách theo sau. Xét cả văn bản đã có trước con trỏ (`before`). Đầu câu nhận dạng coi như có dấu cách phía trước. Không hạ chữ hoa sẵn có.

### 5. Lệnh "xóa từ"
- Cũng chờ khoảng dừng như dấu. Nói "xóa từ"/"xoá từ" thì xóa **một "từ" ngay trước** lệnh và khoảng trắng quanh nó, rồi vẫn **tiếp tục nghe**. "xin chào bạn xóa từ tôi đi" → "Xin chào tôi đi". Nói 2 lần thì xóa 2 từ.
- "Từ" = chuỗi chữ/số (kèm dấu thanh tổ hợp) **hoặc** một chuỗi ký hiệu (một dấu câu) **hoặc** một ký tự xuống dòng (`dropLastWord()`). Ví dụ "xin chào chấm xóa từ" → "Xin chào".
- Nếu trong câu đang nhận dạng **không còn từ nào trước lệnh** (lệnh ở đầu lượt nói), từ cần xóa nằm trong văn bản **đã commit**. Khi đó transformer trả khóa lệnh trong `Result.committedDeletes`. Runtime phải:
  - đưa khóa vào `DELETES_PENDING` nếu chưa có trong `DELETES_DONE` (để không xóa 2 lần khi recognizer gửi lại);
  - khi **không còn composing** (selection cập nhật, candidatesStart < 0): đọc ~1024 ký tự trước con trỏ, tách phần đuôi = văn bản lượt nói hiện tại (`lastOutput`), xóa N từ cuối của phần đầu bằng `dropLastWord`, ghép lại `đầu + " " + đuôi` (chỉ thêm cách khi cả hai không rỗng), rồi thay đoạn khác nhau bằng một thao tác (deleteSurroundingText + commitText trong batch edit);
  - sau đó chuyển PENDING sang DONE. DONE xóa khi bắt đầu lượt nói mới.
- Không bao giờ xóa văn bản đã commit **trong lúc còn composing**: dễ làm IME rối trạng thái.

### 6. Khi văn bản đã bị commit trước khi hết khoảng dừng
Nếu bàn phím commit câu trước khi timer khoảng dừng chạy, lúc timer chạy hãy viết lại đuôi văn bản đã commit (`rewriteCommittedTail()`): đọc 64 ký tự trước con trỏ, chuyển các cụm ở cuối, trả `{deleteCount, replacement}`. Nếu chỉ có 1 từ thì không đổi, vì "chấm" đứng một mình có thể là chữ thật.

### 7. Cụm từ người dùng tự thêm
- Danh sách lưu trong một SharedPreferences string. Định dạng (`serialize/parse`):
  - dòng đầu `v2`;
  - mỗi dòng: `cờ<TAB>cụm từ<TAB>dấu đã escape`;
  - cờ `1`/`0` = bật/tắt, thêm `b` nếu là mặc định;
  - escape: `\\`, `\n`, `\t`.
- Chuỗi rỗng hoặc hỏng thì dùng mặc định. Danh sách cũ không có dòng `v2` thì tự thêm các mặc định mới ("xóa từ", "xoá từ").
- Ràng buộc: cụm từ ≤ 40 ký tự; dấu 1–8 ký tự, không chứa TAB (`isValidPhrase/isValidMark`).
- Màn hình cài đặt (trên Gboard: `GboardVoicePunctuationRulesFeature`):
  - hàng "Thêm cụm từ";
  - hàng "Khôi phục mặc định" (có xác nhận);
  - danh sách các dòng `“cụm từ” → dấu`, dòng phụ "Bật/Tắt · Có sẵn/Tự thêm".
- Hộp thoại sửa:
  - ô cụm từ và ô dấu;
  - hàng nút nhanh `. , ? ! : ; … ( ) " - / ↵ ␣ ⌫` (↵ = xuống dòng, ␣ = dấu cách, ⌫ = xóa từ);
  - checkbox "Bật" (màu tint theo màu chữ để tương phản trên theme tối);
  - nút Lưu / Hủy / Xóa.
- Nhãn hiển thị: `\n` → "↵ Xuống dòng", `" "` → "␣ Dấu cách", `⌫` → "⌫ Xóa từ trước".

### 8. Cài đặt (tên key bên Gboard, đổi cho hợp repo này)
- `pref_voice_spoken_punctuation_enabled` (bool)
- `pref_voice_spoken_punctuation_delay_ms` (int, 500; 250–2000, bước 250; hiển thị "0,5 giây", bỏ số 0 thừa, dấu phẩy thập phân cho vi)
- `pref_voice_spoken_punctuation_rules` (string theo định dạng trên)
- `pref_voice_auto_capitalize_enabled` (bool, mặc định true)

## Kiến trúc runtime trên Gboard (để đối chiếu)
- Hook điểm mọi kết quả giọng nói đi qua (Gboard: `LatinIme.j(result, options, extra)`). Với mỗi hypothesis:
  1. lấy text (nối các segment);
  2. nếu cuối text có cụm chưa xác nhận thì hẹn timer `delay`;
  3. `transform(segments, before, activeRules, CONFIRMED, capitalize)` rồi trả kết quả đã sửa cho bàn phím hiển thị (composing).
- Timer chạy (người nói đã ngừng):
  1. thêm các khóa cuối vào CONFIRMED;
  2. transform lại câu cuối cùng;
  3. **gửi lại** nó qua đúng hàm nhận kết quả của bàn phím (cờ `applying` để hook bỏ qua lần gửi này).
  
  Bàn phím coi đó là cập nhật bình thường nên composing, mic và các câu sau vẫn nhất quán. Trên SwiftKey, `PunctuationGate` (bọc `RecognitionListener`) đã làm việc tương đương: giữ lại kết quả final và đẩy partial. Hãy dùng nó.
- `before` = văn bản trước vùng composing, đọc một lần lúc bắt đầu lượt nói. Theo dõi `onUpdateSelection` (sel, candidatesStart/End) để biết có đang composing không.
- Log ra file `getExternalFilesDir()/voice-punct.log` để debug trên máy thật (logcat Samsung xoay vòng rất nhanh). Ghi mỗi dòng: hyp#, segment, cand, before, out, deletes.

## Ca kiểm tra nhanh (đều có trong test)
| Nói (có ngừng cuối) | Trước con trỏ | Kết quả |
|---|---|---|
| xin chào chấm | "" | `Xin chào. ` |
| thật à dấu chấm hỏi | "" | `Thật à? ` |
| danh sách hai chấm xuống dòng | "" | `Danh sách:\n` |
| xin chào chấm tôi là Hải (chấm đã xác nhận) | "" | `Xin chào. Tôi là Hải` |
| … hai chấm xuống dòng một | "" | `Xin chào. Tôi là Hải:\nMột` |
| chấm điểm bài này (không ngừng) | "abc " | không đổi |
| tôi đi | "Xong rồi. " | `Tôi đi` |
| xin chào bạn xóa từ tôi đi | "" | `Xin chào tôi đi` |
| một hai ba xóa từ xóa từ | "" | `Một` |
| xóa từ tôi đi | "Xin chào bạn" | hypothesis `tôi đi`, committedDeletes=1; sau khi commit thành "Xin chào tôi đi" |
| xóa từ điển (không ngừng sau "từ") | "" | không đổi |
