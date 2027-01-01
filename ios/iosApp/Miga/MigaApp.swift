import Shared
import UIKit

@main
final class AppDelegate: UIResponder, UIApplicationDelegate {
    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        // Here and not with the screen: the system also starts the app in the background, without one.
        MigaIosAppKt.startMiga()
        return true
    }

    func application(
        _ application: UIApplication,
        configurationForConnecting session: UISceneSession,
        options: UIScene.ConnectionOptions
    ) -> UISceneConfiguration {
        let configuration = UISceneConfiguration(name: nil, sessionRole: session.role)
        configuration.delegateClass = SceneDelegate.self
        return configuration
    }
}

/// The whole interface is Compose, shared with Android (see shared/src/commonMain, MigaRoot).
/// It is a view controller of UIKit and not a SwiftUI view so that it decides the colour of the status bar.
final class SceneDelegate: UIResponder, UIWindowSceneDelegate {
    var window: UIWindow?

    func scene(_ scene: UIScene, willConnectTo session: UISceneSession, options: UIScene.ConnectionOptions) {
        guard let scene = scene as? UIWindowScene else { return }
        let window = UIWindow(windowScene: scene)
        window.rootViewController = MigaIosAppKt.MainViewController()
        window.makeKeyAndVisible()
        self.window = window
        // What the app was started with.
        open(options.urlContexts)
        if let shortcut = options.shortcutItem { _ = MigaIosAppKt.openShortcut(type: shortcut.type) }
    }

    func scene(_ scene: UIScene, openURLContexts contexts: Set<UIOpenURLContext>) {
        open(contexts)
    }

    func windowScene(
        _ windowScene: UIWindowScene,
        performActionFor shortcutItem: UIApplicationShortcutItem,
        completionHandler: @escaping (Bool) -> Void
    ) {
        completionHandler(MigaIosAppKt.openShortcut(type: shortcutItem.type))
    }

    private func open(_ contexts: Set<UIOpenURLContext>) {
        for context in contexts { MigaIosAppKt.openInMiga(address: context.url.absoluteString) }
    }
}
