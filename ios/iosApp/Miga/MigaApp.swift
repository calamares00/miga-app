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
/// Self.Context: Shared has a Context of its own.
struct MigaView: UIViewControllerRepresentable {
    func makeUIViewController(context: Self.Context) -> UIViewController {
        MigaIosAppKt.MainViewController()
    }

    func updateUIViewController(_ controller: UIViewController, context: Self.Context) {}
}

/// Apple's SQLite leaves this function out, and the debug build of androidx.sqlite still refers to
/// it (release builds drop the reference). Nothing calls it: it answers SQLITE_ERROR.
@_cdecl("sqlite3_load_extension")
public func sqliteLoadExtensionUnavailable(
    _ database: OpaquePointer?,
    _ file: UnsafePointer<CChar>?,
    _ entryPoint: UnsafePointer<CChar>?,
    _ errorMessage: UnsafeMutablePointer<UnsafeMutablePointer<CChar>?>?
) -> Int32 {
    1
}
