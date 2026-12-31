import Shared
import SwiftUI

@main
struct MigaApp: App {
    var body: some Scene {
        WindowGroup {
            MigaView()
                .ignoresSafeArea()
                .onOpenURL { MigaIosAppKt.openInMiga(address: $0.absoluteString) }
        }
    }
}

/// The whole interface is Compose, shared with Android (see shared/src/commonMain, MigaRoot).
/// Self.Context: Shared has a Context of its own.
struct MigaView: UIViewControllerRepresentable {
    func makeUIViewController(context: Self.Context) -> UIViewController {
        MigaIosAppKt.MainViewController()
    }

    func updateUIViewController(_ controller: UIViewController, context: Self.Context) {}
}
