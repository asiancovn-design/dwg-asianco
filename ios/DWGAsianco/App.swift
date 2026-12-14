import UIKit
import WebKit
import UniformTypeIdentifiers

@main
class AppDelegate: UIResponder, UIApplicationDelegate {
    var window: UIWindow?
    let vc = ViewController()

    func application(_ application: UIApplication, didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        window = UIWindow(frame: UIScreen.main.bounds)
        window?.rootViewController = vc
        window?.makeKeyAndVisible()
        if let url = launchOptions?[.url] as? URL { vc.open(url) }
        return true
    }

    // "Mở bằng DWG ASIANCO" từ Tệp, Zalo, Mail…
    func application(_ app: UIApplication, open url: URL, options: [UIApplication.OpenURLOptionsKey: Any] = [:]) -> Bool {
        vc.open(url); return true
    }
}

/// Serves the bundled web app at app://local/… so fetch() and ES modules work offline.
final class LocalScheme: NSObject, WKURLSchemeHandler {
    let root = Bundle.main.resourceURL!.appendingPathComponent("www")
    var incoming: (data: Data, name: String)?

    func webView(_ webView: WKWebView, start task: WKURLSchemeTask) {
        guard let url = task.request.url else { return }
        var data: Data?
        var path = url.path
        if path.isEmpty || path == "/" { path = "/index.html" }
        if path == "/__incoming" { data = incoming?.data }
        else {
            let file = root.appendingPathComponent(String(path.dropFirst()))
            if file.standardizedFileURL.path.hasPrefix(root.standardizedFileURL.path) { data = try? Data(contentsOf: file) }
        }
        guard let body = data else {
            task.didReceive(HTTPURLResponse(url: url, statusCode: 404, httpVersion: "HTTP/1.1", headerFields: [:])!)
            task.didFinish(); return
        }
        let types = ["html": "text/html; charset=utf-8", "js": "text/javascript; charset=utf-8", "mjs": "text/javascript; charset=utf-8",
                     "wasm": "application/wasm", "png": "image/png", "json": "application/json", "webmanifest": "application/manifest+json", "css": "text/css"]
        let mime = types[(path as NSString).pathExtension.lowercased()] ?? "application/octet-stream"
        let resp = HTTPURLResponse(url: url, statusCode: 200, httpVersion: "HTTP/1.1",
                                   headerFields: ["Content-Type": mime, "Content-Length": String(body.count), "Access-Control-Allow-Origin": "*"])!
        task.didReceive(resp); task.didReceive(body); task.didFinish()
    }
    func webView(_ webView: WKWebView, stop task: WKURLSchemeTask) {}
}

final class ViewController: UIViewController, WKScriptMessageHandler, WKUIDelegate, WKNavigationDelegate {
    var web: WKWebView!
    let scheme = LocalScheme()
    var loaded = false
    var pending: URL?

    override func loadView() {
        let cfg = WKWebViewConfiguration()
        cfg.setURLSchemeHandler(scheme, forURLScheme: "app")
        let js = """
        window.AsiancoApp = {
          shareText: function(t){ window.webkit.messageHandlers.app.postMessage({k:'text', t:t}); },
          shareImage: function(b64, name){ window.webkit.messageHandlers.app.postMessage({k:'image', b:b64, n:name}); }
        };
        """
        cfg.userContentController.addUserScript(WKUserScript(source: js, injectionTime: .atDocumentStart, forMainFrameOnly: true))
        cfg.userContentController.add(self, name: "app")
        cfg.allowsInlineMediaPlayback = true
        web = WKWebView(frame: .zero, configuration: cfg)
        web.scrollView.bounces = false
        web.scrollView.contentInsetAdjustmentBehavior = .never
        web.isOpaque = false
        web.backgroundColor = .white
        web.uiDelegate = self
        web.navigationDelegate = self
        view = web
    }

    override func viewDidLoad() {
        super.viewDidLoad()
        web.load(URLRequest(url: URL(string: "app://local/index.html")!))
    }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        loaded = true
        if let u = pending { pending = nil; open(u) }
    }

    func open(_ url: URL) {
        guard loaded else { pending = url; return }
        let access = url.startAccessingSecurityScopedResource()
        defer { if access { url.stopAccessingSecurityScopedResource() } }
        guard let data = try? Data(contentsOf: url) else { return }
        scheme.incoming = (data, url.lastPathComponent)
        let name = url.lastPathComponent.replacingOccurrences(of: "\\", with: "").replacingOccurrences(of: "'", with: "\\'")
        web.evaluateJavaScript("window.openFromUrl && window.openFromUrl('app://local/__incoming?' + Date.now(), '\(name)')")
    }

    func userContentController(_ ucc: WKUserContentController, didReceive message: WKScriptMessage) {
        guard let m = message.body as? [String: Any], let k = m["k"] as? String else { return }
        var items: [Any] = []
        if k == "text", let t = m["t"] as? String { items = [t] }
        if k == "image", let b = m["b"] as? String, let d = Data(base64Encoded: b) {
            let name = (m["n"] as? String) ?? "DWG-ASIANCO.jpg"
            let f = FileManager.default.temporaryDirectory.appendingPathComponent(name)
            try? d.write(to: f); items = [f]
        }
        guard !items.isEmpty else { return }
        let av = UIActivityViewController(activityItems: items, applicationActivities: nil)
        av.popoverPresentationController?.sourceView = view
        av.popoverPresentationController?.sourceRect = CGRect(x: view.bounds.midX, y: view.bounds.maxY - 80, width: 1, height: 1)
        present(av, animated: true)
    }

    // JS alert/confirm
    func webView(_ webView: WKWebView, runJavaScriptAlertPanelWithMessage message: String, initiatedByFrame frame: WKFrameInfo, completionHandler: @escaping () -> Void) {
        let a = UIAlertController(title: nil, message: message, preferredStyle: .alert)
        a.addAction(UIAlertAction(title: "OK", style: .default) { _ in completionHandler() })
        present(a, animated: true)
    }
    func webView(_ webView: WKWebView, runJavaScriptConfirmPanelWithMessage message: String, initiatedByFrame frame: WKFrameInfo, completionHandler: @escaping (Bool) -> Void) {
        let a = UIAlertController(title: nil, message: message, preferredStyle: .alert)
        a.addAction(UIAlertAction(title: "Hủy", style: .cancel) { _ in completionHandler(false) })
        a.addAction(UIAlertAction(title: "OK", style: .default) { _ in completionHandler(true) })
        present(a, animated: true)
    }
    // links (asianco.vn) open in Safari
    func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        if let u = action.request.url, u.scheme == "http" || u.scheme == "https" { UIApplication.shared.open(u); decisionHandler(.cancel); return }
        decisionHandler(.allow)
    }
    func webView(_ webView: WKWebView, createWebViewWith configuration: WKWebViewConfiguration, for action: WKNavigationAction, windowFeatures: WKWindowFeatures) -> WKWebView? {
        if let u = action.request.url { UIApplication.shared.open(u) }
        return nil
    }
    override var preferredStatusBarStyle: UIStatusBarStyle { .darkContent }
}
