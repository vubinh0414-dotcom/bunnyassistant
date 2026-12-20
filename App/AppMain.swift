import UIKit

@main
final class AppDelegate: UIResponder, UIApplicationDelegate {}

@objc(SceneDelegate)
final class SceneDelegate: UIResponder, UIWindowSceneDelegate {
    var window: UIWindow?

    func scene(_ scene: UIScene, willConnectTo session: UISceneSession, options connectionOptions: UIScene.ConnectionOptions) {
        guard let windowScene = scene as? UIWindowScene else { return }
        let w = UIWindow(windowScene: windowScene)
        w.backgroundColor = .black
        w.rootViewController = RootViewController()
        w.makeKeyAndVisible()
        window = w
        // mở app lần đầu bằng bunny://...
        if let url = connectionOptions.urlContexts.first?.url, let root = w.rootViewController as? RootViewController {
            root.handle(url: url)
        }
    }

    /// App đang chạy hoặc ở nền mà nhận bunny://...
    func scene(_ scene: UIScene, openURLContexts URLContexts: Set<UIOpenURLContext>) {
        if let url = URLContexts.first?.url, let root = window?.rootViewController as? RootViewController {
            root.handle(url: url)
        }
    }
}
