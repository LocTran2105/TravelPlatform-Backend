// Hộp thư giả lập cho kiểm thử: nhận email qua SMTP (cổng 2525) và cho đọc lại qua HTTP (cổng 1080).
//   GET    /messages?to=<email>   -> danh sách thư gửi tới email đó (mới nhất ở cuối)
//   DELETE /messages               -> xóa hết thư
// Backend chạy kiểm thử trỏ spring.mail.host=localhost, spring.mail.port=2525, không TLS, không xác thực.
const { SMTPServer } = require('smtp-server');
const { simpleParser } = require('mailparser');
const http = require('http');

const SMTP_PORT = Number(process.env.MAIL_SINK_SMTP_PORT || 2525);
const HTTP_PORT = Number(process.env.MAIL_SINK_HTTP_PORT || 1080);
let messages = [];

const smtp = new SMTPServer({
  authOptional: true,
  // Backend luôn gửi tài khoản SMTP (spring.mail.username) nên phải chấp nhận AUTH qua kết nối không mã hóa
  allowInsecureAuth: true,
  onAuth(auth, session, callback) { callback(null, { user: auth.username || 'test' }); },
  disabledCommands: ['STARTTLS'],
  logger: false,
  onData(stream, session, callback) {
    simpleParser(stream)
      .then((mail) => {
        const to = (mail.to && mail.to.value ? mail.to.value.map((a) => a.address.toLowerCase()) : []);
        messages.push({ to, subject: mail.subject || '', text: mail.text || '', html: mail.html || '', date: new Date().toISOString() });
        callback();
      })
      .catch((err) => callback(err));
  },
});
smtp.listen(SMTP_PORT, () => console.log(`[mail-sink] SMTP :${SMTP_PORT}`));

http.createServer((req, res) => {
  const url = new URL(req.url, `http://localhost:${HTTP_PORT}`);
  if (url.pathname === '/messages' && req.method === 'DELETE') {
    messages = [];
    res.writeHead(204).end();
    return;
  }
  if (url.pathname === '/messages') {
    const to = (url.searchParams.get('to') || '').toLowerCase();
    const list = to ? messages.filter((m) => m.to.includes(to)) : messages;
    res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8' });
    res.end(JSON.stringify(list));
    return;
  }
  res.writeHead(404).end();
}).listen(HTTP_PORT, () => console.log(`[mail-sink] HTTP :${HTTP_PORT}`));
