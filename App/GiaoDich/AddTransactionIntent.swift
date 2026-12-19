import AppIntents

/// Hành động hiện trong app Phím tắt: "Thêm giao dịch từ thông báo" (đi vào app Giao dịch).
/// Giữ nguyên tên struct để các tự động hoá đã tạo từ bản Thỏ thủ quỹ cũ vẫn chạy.
struct AddTransactionTextIntent: AppIntent {
    static let title: LocalizedStringResource = "Thêm giao dịch từ thông báo"
    static let description = IntentDescription("Gửi nội dung thông báo ngân hàng vào Giao dịch.")
    static let openAppWhenRun: Bool = false

    @Parameter(title: "Nội dung")
    var text: String

    static var parameterSummary: some ParameterSummary {
        Summary("Thêm giao dịch từ \(\.$text)")
    }

    func perform() async throws -> some IntentResult & ProvidesDialog {
        TxStore.append(text)
        return .result(dialog: "Đã lưu")
    }
}
