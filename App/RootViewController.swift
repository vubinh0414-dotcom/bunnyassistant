import UIKit
import WebKit

/// Khung app lớn "Bunny Assistant": 3 app nhỏ nằm chồng nhau, vuốt từ trái sang phải để kéo app trượt ra,
/// lộ ngăn kéo nền đen với 3 biểu tượng trắng ở giữa màn hình (kiểu BlackBerry Hub).
final class RootViewController: UIViewController, UIGestureRecognizerDelegate {
    private let tx = TxHost()
    private let neko = NekoHost()
    private let noti = NotiHost()
    private var hosts: [SubHost] { [tx, neko, noti] }

    private let titles = ["Giao dịch", "Tiết kiệm", "Lịch sử thông báo"]
    private let iconNames = ["DrawerGiaoDich", "DrawerTietKiem", "DrawerLichSu"]

    private let drawerWidth: CGFloat = 92
    private let drawer = UIView()
    private let content = UIView()
    private let shield = UIControl()       // chắn chạm lên app khi ngăn kéo đang mở, bấm vào để đóng
    private let cover = UIView()           // che nội dung khi ra khỏi app (ảnh đa nhiệm) và lúc mới mở
    private var buttons: [UIButton] = []
    private var pan: UIPanGestureRecognizer!

    private static let savedKey = "bunny.selectedApp"
    private static func savedIndex() -> Int {
        let v = UserDefaults.standard.integer(forKey: savedKey)
        return (0...2).contains(v) ? v : 0
    }
    private var selected = RootViewController.savedIndex()
    private var preferred = RootViewController.savedIndex()   // app nhỏ người dùng chọn lần cuối (nhớ cả khi tắt app)
    private var progress: CGFloat = 0      // 0 = đóng, 1 = mở
    private var dragStart: CGFloat = 0
    private var isOpen = false
    private var locked = false            // màn hình khoá của Giao dịch đang hiện: khoá cả app lớn
    private var txIsReady = false

    // MARK: - dựng giao diện

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black

        buildDrawer()

        content.frame = view.bounds
        content.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        content.backgroundColor = .black
        content.clipsToBounds = true
        content.layer.cornerCurve = .continuous
        view.addSubview(content)

        for (i, h) in hosts.enumerated() {
            let w = h.webView
            w.frame = content.bounds
            w.autoresizingMask = [.flexibleWidth, .flexibleHeight]
            w.isHidden = (i != selected)
            content.addSubview(w)
        }

        shield.frame = content.bounds
        shield.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        shield.isHidden = true
        shield.addTarget(self, action: #selector(closeDrawer), for: .touchUpInside)
        content.addSubview(shield)

        let logo = UIImageView(image: UIImage(named: "BunnyLogo"))
        logo.contentMode = .scaleAspectFit
        logo.translatesAutoresizingMaskIntoConstraints = false
        cover.backgroundColor = .black
        cover.frame = view.bounds
        cover.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        cover.addSubview(logo)
        NSLayoutConstraint.activate([
            logo.centerXAnchor.constraint(equalTo: cover.centerXAnchor),
            logo.centerYAnchor.constraint(equalTo: cover.centerYAnchor),
            logo.widthAnchor.constraint(equalToConstant: 132),
            logo.heightAnchor.constraint(equalToConstant: 132),
        ])
        view.addSubview(cover)

        let g = UIPanGestureRecognizer(target: self, action: #selector(onPan(_:)))
        g.delegate = self
        view.addGestureRecognizer(g)
        pan = g

        tx.onLockChange = { [weak self] on in self?.setLocked(on) }
        tx.onReady = { [weak self] in self?.txReady() }

        let nc = NotificationCenter.default
        nc.addObserver(self, selector: #selector(willResign), name: UIApplication.willResignActiveNotification, object: nil)
        nc.addObserver(self, selector: #selector(didBecomeActive), name: UIApplication.didBecomeActiveNotification, object: nil)

        setProgress(0)
        styleButtons()
    }

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        // phòng khi trang Giao dịch không báo "đã tải xong"
        DispatchQueue.main.asyncAfter(deadline: .now() + 2.5) { [weak self] in
            guard let self = self, !self.cover.isHidden, UIApplication.shared.applicationState == .active else { return }
            self.txIsReady = true
            self.tx.queryLock { on in self.setLocked(on); self.hideCover() }
        }
    }

    private func buildDrawer() {
        drawer.frame = CGRect(x: 0, y: 0, width: drawerWidth, height: view.bounds.height)
        drawer.autoresizingMask = [.flexibleHeight]
        view.addSubview(drawer)

        let stack = UIStackView()
        stack.axis = .vertical
        stack.alignment = .center
        stack.spacing = 22
        stack.translatesAutoresizingMaskIntoConstraints = false
        for i in 0..<titles.count {
            let b = UIButton(type: .custom)
            b.setImage(icon(iconNames[i]), for: .normal)
            b.tintColor = .white
            b.layer.cornerRadius = 20
            b.layer.cornerCurve = .continuous
            b.accessibilityLabel = titles[i]
            b.translatesAutoresizingMaskIntoConstraints = false
            b.widthAnchor.constraint(equalToConstant: 64).isActive = true
            b.heightAnchor.constraint(equalToConstant: 64).isActive = true
            b.addAction(UIAction { [weak self] _ in self?.select(i, animated: true) }, for: .touchUpInside)
            stack.addArrangedSubview(b)
            buttons.append(b)
        }
        drawer.addSubview(stack)
        NSLayoutConstraint.activate([
            stack.centerXAnchor.constraint(equalTo: drawer.centerXAnchor),
            stack.centerYAnchor.constraint(equalTo: drawer.centerYAnchor),
        ])
    }

    private func icon(_ name: String) -> UIImage? {
        guard let img = UIImage(named: name) else { return nil }
        let size = CGSize(width: 40, height: 40)
        let out = UIGraphicsImageRenderer(size: size).image { _ in img.draw(in: CGRect(origin: .zero, size: size)) }
        return out.withRenderingMode(.alwaysTemplate)
    }

    private func styleButtons() {
        for (i, b) in buttons.enumerated() {
            let on = (i == selected)
            b.alpha = on ? 1 : 0.55
            b.backgroundColor = on ? UIColor.white.withAlphaComponent(0.16) : .clear
            b.accessibilityTraits = on ? [.button, .selected] : [.button]
        }
    }

    // MARK: - ngăn kéo

    private func setProgress(_ p: CGFloat) {
        progress = min(max(p, 0), 1)
        content.transform = CGAffineTransform(translationX: drawerWidth * progress, y: 0)
        content.layer.cornerRadius = 26 * progress
        drawer.alpha = progress
        drawer.transform = CGAffineTransform(translationX: -26 * (1 - progress), y: 0)
        if progress > 0.02 { shield.isHidden = false }
        if progress == 0 { shield.isHidden = true }
    }

    private func animate(to target: CGFloat) {
        isOpen = target > 0.5
        UIView.animate(withDuration: 0.3, delay: 0, usingSpringWithDamping: 0.92, initialSpringVelocity: 0.3,
                       options: [.allowUserInteraction, .beginFromCurrentState]) {
            self.setProgress(target)
        }
    }

    @objc private func closeDrawer() { animate(to: 0) }

    @objc private func onPan(_ g: UIPanGestureRecognizer) {
        switch g.state {
        case .began:
            dragStart = progress
            // dừng cuộn dọc của trang web đang bên dưới
            let sp = hosts[selected].webView.scrollView.panGestureRecognizer
            sp.isEnabled = false
            sp.isEnabled = true
        case .changed:
            setProgress(dragStart + g.translation(in: view).x / drawerWidth)
        case .ended:
            let vx = g.velocity(in: view).x
            var target: CGFloat = progress > 0.5 ? 1 : 0
            if vx > 500 { target = 1 } else if vx < -500 { target = 0 }
            animate(to: target)
        case .cancelled, .failed:
            animate(to: progress > 0.5 ? 1 : 0)
        default:
            break
        }
    }

    func gestureRecognizerShouldBegin(_ g: UIGestureRecognizer) -> Bool {
        guard g === pan else { return true }
        if locked || !cover.isHidden { return false }
        let t = pan.translation(in: view)
        if isOpen { return abs(t.x) > abs(t.y) }          // đang mở: vuốt ngang để đóng
        guard t.x > 0, abs(t.x) > abs(t.y) * 1.2 else { return false }
        let hub = hosts[selected].hub
        if hub.blocked { return false }                    // chạm vào ô nhập, danh sách cuộn ngang, hộp thoại...
        if hub.navTop >= 0 {
            let startY = pan.location(in: view).y - t.y
            if startY >= hub.navTop - 24 { return false }  // thanh menu dưới có cách vuốt riêng để đổi tab
        }
        return true
    }

    func gestureRecognizer(_ g: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool {
        true
    }

    // MARK: - chọn app nhỏ

    private func select(_ i: Int, animated: Bool) {
        if i != selected {
            hosts[selected].webView.isHidden = true
            selected = i
            hosts[i].webView.isHidden = false
            if i == 2 { noti.refresh() }
            styleButtons()
            UIImpactFeedbackGenerator(style: .light).impactOccurred()
        }
        if animated {
            preferred = i
            UserDefaults.standard.set(i, forKey: RootViewController.savedKey)
        }
        if animated { animate(to: 0) } else { isOpen = false; setProgress(0) }
    }

    // MARK: - mở bằng địa chỉ bunny://

    /// bunny://giaodich, bunny://tietkiem, bunny://lichsu: mở thẳng app nhỏ tương ứng.
    func handle(url: URL) {
        guard url.scheme?.lowercased() == "bunny" else { return }
        var key = (url.host ?? "").lowercased()
        if key.isEmpty { key = url.pathComponents.dropFirst().first?.lowercased() ?? "" }
        let map: [String: Int] = ["giaodich": 0, "tx": 0, "tietkiem": 1, "neko": 1, "lichsu": 2, "thongbao": 2]
        guard let i = map[key] else { return }
        if locked {
            // đang khoá: mở khoá xong mới vào app nhỏ được chọn
            preferred = i
            UserDefaults.standard.set(i, forKey: RootViewController.savedKey)
            return
        }
        select(i, animated: true)
    }

    // MARK: - khoá ứng dụng (chỉ cài trong Giao dịch, áp dụng cho cả app lớn)

    private func setLocked(_ on: Bool) {
        guard on != locked else { return }
        locked = on
        pan.isEnabled = !on
        drawer.isHidden = on
        if on {
            select(0, animated: false)          // khoá hiện thì đưa Giao dịch lên trên cùng
        } else if selected != preferred {
            select(preferred, animated: false)  // mở khoá xong quay lại app nhỏ đang dùng dở
        }
    }

    private func txReady() {
        txIsReady = true
        tx.queryLock { [weak self] on in
            self?.setLocked(on)
            self?.hideCover()
        }
    }

    private func hideCover() { cover.isHidden = true }

    private func showCover() {
        view.bringSubviewToFront(cover)
        cover.isHidden = false
    }

    // MARK: - vòng đời app

    @objc private func willResign() {
        tx.appInactive()
        // Khoá đang hiện hoặc đang hỏi Face ID thì chính màn hình đó đã che rồi
        if !locked && !tx.authInFlight { showCover() }
    }

    @objc private func didBecomeActive() {
        tx.becameActive()
        noti.becameActive()
        guard txIsReady else { return }   // mới mở app: chờ trang Giao dịch tải xong
        tx.appActive { [weak self] lockedNow in
            self?.setLocked(lockedNow)
            self?.hideCover()
        }
    }
}
