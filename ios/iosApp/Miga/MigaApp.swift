import Shared
import SwiftUI

@main
struct MigaApp: App {
    var body: some Scene {
        WindowGroup {
            MigaView().ignoresSafeArea()
        }
    }
}

/// The whole interface is Compose, shared with Android (see shared/src/commonMain/kotlin/app).
struct MigaView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MigaIosAppKt.MainViewController()
    }

    func updateUIViewController(_ controller: UIViewController, context: Context) {}
}
