import AppIntents

/// Cả 2 hành động Phím tắt của app lớn: tự động hoá "Thông báo" có thể gọi 1 hoặc cả 2 để vừa ghi giao dịch vừa lưu lịch sử thông báo.
struct BunnyShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(
            intent: AddTransactionTextIntent(),
            phrases: ["Thêm giao dịch trong \(.applicationName)"],
            shortTitle: "Thêm giao dịch",
            systemImageName: "plus.circle"
        )
        AppShortcut(
            intent: SaveNotificationIntent(),
            phrases: ["Lưu thông báo vào \(.applicationName)"],
            shortTitle: "Lưu thông báo",
            systemImageName: "bell.badge"
        )
    }
}
