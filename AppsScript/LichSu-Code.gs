// Dán vào Google Sheet > Tiện ích mở rộng > Apps Script
// Đổi TOKEN thành chuỗi riêng của bạn, rồi Triển khai > Ứng dụng web
// (Thực thi: Tôi · Ai có quyền truy cập: Bất kỳ ai)
const TOKEN = 'DOI_CHUOI_NAY';
const HEAD = ['id', 'thời gian', 'app', 'tiêu đề', 'tiêu đề phụ', 'nội dung', 'ts', 'bundle'];

function doPost(e) {
  const req = JSON.parse(e.postData.contents);
  if (TOKEN === 'DOI_CHUOI_NAY' || req.token !== TOKEN) return out({ ok: false, error: 'Sai token (hoặc chưa đổi TOKEN trong script)' });
  const lock = LockService.getScriptLock();
  lock.waitLock(30000);
  try {
    const ss = SpreadsheetApp.getActiveSpreadsheet();
    // Cài đặt, lưu trữ, ảnh đại diện, quy tắc... lưu thành 1 chuỗi JSON chia nhiều ô ở sheet "CaiDat" (đừng sửa tay)
    if (req.action === 'pushSettings' || req.action === 'pullSettings') {
      const cs = ss.getSheetByName('CaiDat') || ss.insertSheet('CaiDat');
      if (req.action === 'pullSettings') {
        const n = cs.getLastRow();
        const vals = n > 1 ? cs.getRange(2, 1, n - 1, 1).getValues() : [];
        return out({ ok: true, settings: true, blob: vals.map(r => String(r[0])).join(''), updated: String(cs.getRange(1, 2).getValue() || '') });
      }
      const blob = String(req.blob || ''), CHUNK = 40000, parts = [];
      for (let i = 0; i < blob.length; i += CHUNK) parts.push([blob.slice(i, i + CHUNK)]);
      cs.clear();
      cs.getRange(1, 1, 1, 2).setValues([['cài đặt (JSON, chia nhiều ô, đừng sửa tay)', new Date().toISOString()]]);
      if (parts.length) { const rg = cs.getRange(2, 1, parts.length, 1); rg.setNumberFormat('@'); rg.setValues(parts); }
      return out({ ok: true, settings: true, chunks: parts.length });
    }
    const sh = ss.getSheetByName('ThongBao') || ss.insertSheet('ThongBao');
    if (sh.getLastRow() === 0) sh.appendRow(HEAD);
    const rows = sh.getLastRow() > 1 ? sh.getRange(2, 1, sh.getLastRow() - 1, HEAD.length).getValues() : [];
    if (req.action === 'pull') {
      return out({ ok: true, items: rows.map(r => ({ id: String(r[0]), app: String(r[2]), title: String(r[3]), sub: String(r[4]), body: String(r[5]), ts: Number(r[6]), bundle: String(r[7] || '') })) });
    }
    const have = new Set(rows.map(r => String(r[0])));
    const add = (req.items || []).filter(i => !have.has(i.id)).map(i =>
      [i.id, Utilities.formatDate(new Date(i.ts), 'Asia/Ho_Chi_Minh', 'yyyy-MM-dd HH:mm:ss'), i.app, i.title, i.sub, i.body, String(i.ts), i.bundle || '']);
    if (add.length) {
      const range = sh.getRange(sh.getLastRow() + 1, 1, add.length, HEAD.length);
      range.setNumberFormat('@');   // lưu dạng chữ, "+500.000" không bị hiểu thành công thức
      range.setValues(add);
    }
    return out({ ok: true, added: add.length });
  } finally {
    lock.releaseLock();
  }
}

function out(o) {
  return ContentService.createTextOutput(JSON.stringify(o)).setMimeType(ContentService.MimeType.JSON);
}
