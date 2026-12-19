import AppIntents
import Foundation

// Các ô giống Renotify: mỗi ô nhận đúng biến cùng tên của trigger "Thông báo"
struct SaveNotificationIntent: AppIntent {
    static var title: LocalizedStringResource = "Lưu thông báo"
    static var description = IntentDescription("Lưu một thông báo vào Lịch sử thông báo")
    static var openAppWhenRun = false
    static var authenticationPolicy: IntentAuthenticationPolicy = .alwaysAllowed

    @Parameter(title: "Ứng dụng") var app: String
    @Parameter(title: "Tiêu đề") var heading: String?
    @Parameter(title: "Phụ đề") var sub: String?
    @Parameter(title: "Nội dung") var body: String?
    @Parameter(title: "Ngày") var date: Date?
    @Parameter(title: "Bundle ID") var bundleID: String?

    static var parameterSummary: some ParameterSummary {
        Summary("Lưu thông báo từ \(\.$app)") {
            \.$heading
            \.$sub
            \.$body
            \.$date
            \.$bundleID
        }
    }

    func perform() async throws -> some IntentResult {
        let when = date ?? Date()
        try NotiStore.shared.addLive(NotiItem(id: UUID().uuidString, app: app, title: heading ?? "", sub: sub ?? "",
                                      body: body ?? "", ts: (when.timeIntervalSince1970 * 1000).rounded(),
                                      bundle: bundleID))
        return .result()
    }
}
