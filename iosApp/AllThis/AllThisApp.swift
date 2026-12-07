import SwiftUI
import AllThisShared

/// App de iPhone: toda la interfaz es la de Compose (ios-shared); aquí solo se abre su ventana.
@main
struct AllThisApp: App {
    var body: some Scene {
        WindowGroup {
            ComposeView().ignoresSafeArea(.all)
        }
    }
}

struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
