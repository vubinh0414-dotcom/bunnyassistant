import Foundation

extension Notification.Name { static let storeChanged = Notification.Name("storeChanged") }

struct NotiItem: Codable {
    var id: String
    var app: String
    var title: String
    var sub: String
    var body: String
    var ts: Double   // mili giây
    var bundle: String? = nil
}

final class NotiStore {
    static let shared = NotiStore()
    private let lock = NSLock()
    private let url: URL

    private init() {
        let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        url = dir.appendingPathComponent("notifications.json")
    }

    // Lỗi đọc thì ném ra, không trả mảng rỗng, để không ghi đè mất dữ liệu
    private func read() throws -> [NotiItem] {
        guard FileManager.default.fileExists(atPath: url.path) else { return [] }
        let data = try Data(contentsOf: url)
        do { return try JSONDecoder().decode([NotiItem].self, from: data) }
        catch {
            let bad = url.deletingLastPathComponent().appendingPathComponent("corrupt-\(Int(Date().timeIntervalSince1970)).json")
            try FileManager.default.moveItem(at: url, to: bad)
            return []
        }
    }

    // Cho phép ghi khi máy đang khoá (sau lần mở khoá đầu tiên)
    private func write(_ items: [NotiItem]) throws {
        let data = try JSONEncoder().encode(items)
        try data.write(to: url, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
    }

    private func pruned(_ items: [NotiItem]) -> [NotiItem] {
        let days = UserDefaults.standard.integer(forKey: "retentionDays")   // 0 = vĩnh viễn
        guard days > 0 else { return items }
        let limit = (Date().timeIntervalSince1970 - Double(days) * 86400) * 1000
        return items.filter { $0.ts >= limit }
    }

    func list() throws -> [NotiItem] {
        lock.lock(); defer { lock.unlock() }
        let all = try read()
        let kept = pruned(all)
        if kept.count != all.count { try write(kept) }
        return kept
    }

    func addLive(_ item: NotiItem) throws {
        lock.lock(); defer { lock.unlock() }
        var all = try read()
        // Phím tắt đôi khi chạy 2 lần cho cùng 1 thông báo
        if all.suffix(10).contains(where: { $0.app == item.app && $0.title == item.title && $0.sub == item.sub && $0.body == item.body && abs($0.ts - item.ts) < 3000 }) { return }
        all.append(item)
        try write(pruned(all))
        NotificationCenter.default.post(name: .storeChanged, object: nil)
    }

    func merge(_ items: [NotiItem]) throws -> Int {
        lock.lock(); defer { lock.unlock() }
        var all = try read()
        var ids = Set(all.map { $0.id })
        var n = 0
        for i in items where !ids.contains(i.id) { all.append(i); ids.insert(i.id); n += 1 }
        try write(pruned(all))
        return n
    }

    func delete(_ ids: Set<String>) throws {
        lock.lock(); defer { lock.unlock() }
        try write(try read().filter { !ids.contains($0.id) })
    }
}
