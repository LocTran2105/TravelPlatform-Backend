/**
 * Tạo 2 Google Form cho thực nghiệm TC2.7.
 * Cách dùng: mở https://script.google.com > Dự án mới > dán toàn bộ file này > chọn hàm taoForm > Chạy.
 * Link của 2 form hiện trong Nhật ký thực thi (Execution log).
 */
function taoForm() {
  const formA = taoFormA_();
  const formB = taoFormB_();
  [['Form A (trước buổi)', formA], ['Form B (sau buổi)', formB]].forEach(function (f) {
    if (typeof f[1].setPublished === 'function') f[1].setPublished(true);
    Logger.log(f[0] + '\n  Gửi người tham gia: ' + f[1].getPublishedUrl() + '\n  Chỉnh sửa: ' + f[1].getEditUrl());
  });
}

function themMa_(form) {
  form.addTextItem().setTitle('Mã người tham gia')
    .setHelpText('Người điều phối cho bạn biết mã này, ví dụ P01.').setRequired(true);
}

function chon_(form, title, values) {
  form.addMultipleChoiceItem().setTitle(title).setChoiceValues(values).setRequired(true);
}

function taoFormA_() {
  const form = FormApp.create('TravelPlatform – Form A: Đồng ý tham gia và thông tin chung');
  form.setCollectEmail(false);
  form.setDescription(
    'Nhóm sinh viên HCMUTE mời bạn dùng thử trang web lập kế hoạch du lịch TravelPlatform.\n\n' +
    '• Bạn làm 8 việc trên trang web rồi trả lời một bảng hỏi, khoảng 35–40 phút.\n' +
    '• Nhóm ghi lại kết quả, thời gian làm và nhận xét của bạn dưới dạng mã số, không kèm tên.\n' +
    '• Bản ghi màn hình (nếu bạn đồng ý) chỉ nhóm và giảng viên xem, xóa sau khi bảo vệ đề tài.\n' +
    '• Bạn có thể dừng hoặc yêu cầu xóa dữ liệu bất cứ lúc nào, không cần nêu lý do.');
  themMa_(form);
  chon_(form, 'Tôi đã đọc thông tin trên và đồng ý tham gia.', ['Đồng ý', 'Không đồng ý']);
  chon_(form, 'Tôi đồng ý cho ghi màn hình và giọng nói trong buổi này.', ['Đồng ý', 'Không đồng ý']);
  chon_(form, 'Nhóm tuổi của bạn', ['Dưới 18', '18–22', '23–27', '28–35', 'Trên 35']);
  chon_(form, 'Công việc hiện tại', ['Sinh viên HCMUTE', 'Sinh viên trường khác', 'Đi làm', 'Khác']);
  chon_(form, 'Trong 12 tháng qua, bạn đi du lịch tự túc mấy lần?', ['Chưa lần nào', '1 lần', '2–3 lần', '4 lần trở lên']);
  form.addCheckboxItem().setTitle('Bạn thường lên kế hoạch du lịch bằng gì?')
    .setChoiceValues(['Google Maps', 'Excel / Google Sheets', 'Ghi chú, giấy', 'Nhóm chat (Zalo, Messenger…)', 'Ứng dụng du lịch', 'Không lên kế hoạch'])
    .showOtherOption(true).setRequired(true);
  chon_(form, 'Bạn đã từng dùng TravelPlatform chưa?', ['Chưa', 'Rồi']);
  return form;
}

function taoFormB_() {
  const form = FormApp.create('TravelPlatform – Form B: Đánh giá sau khi dùng');
  form.setCollectEmail(false);
  form.setDescription('Hãy trả lời theo cảm nhận đầu tiên của bạn. Không có câu trả lời đúng hay sai.');
  themMa_(form);
  // Giữ nguyên thứ tự và câu chữ như nfr/sus/README.md: câu lẻ tích cực, câu chẵn tiêu cực.
  [
    'Tôi nghĩ tôi sẽ muốn dùng hệ thống này thường xuyên.',
    'Tôi thấy hệ thống phức tạp một cách không cần thiết.',
    'Tôi thấy hệ thống dễ sử dụng.',
    'Tôi nghĩ tôi cần người hỗ trợ kỹ thuật mới dùng được hệ thống này.',
    'Tôi thấy các chức năng của hệ thống được kết hợp tốt với nhau.',
    'Tôi thấy hệ thống có quá nhiều điểm không nhất quán.',
    'Tôi nghĩ phần lớn mọi người sẽ học cách dùng hệ thống này rất nhanh.',
    'Tôi thấy hệ thống rất rườm rà khi sử dụng.',
    'Tôi cảm thấy rất tự tin khi dùng hệ thống.',
    'Tôi cần học nhiều thứ trước khi có thể dùng hệ thống này.'
  ].forEach(function (cau, i) {
    form.addScaleItem().setTitle((i + 1) + '. ' + cau).setBounds(1, 5)
      .setLabels('Hoàn toàn không đồng ý', 'Hoàn toàn đồng ý').setRequired(true);
  });
  form.addParagraphTextItem().setTitle('Điều gì làm bạn khó chịu nhất khi dùng trang web?');
  form.addParagraphTextItem().setTitle('Nếu được thay đổi một điều, bạn muốn thay đổi gì?');
  return form;
}
