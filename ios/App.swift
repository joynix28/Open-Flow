// Open Flow pour iPhone et iPad. L'interface est celle du web ; le micro, la reconnaissance d'Apple et le réseau sont ici.
import AppIntents
import AVFoundation
import Speech
import SwiftUI
import WebKit

@main
struct OpenFlowApp: App {
    var body: some Scene {
        WindowGroup {
            Page().ignoresSafeArea().background(Color("Launch"))
                .onOpenURL { if $0.host == "dictate" { Bridge.shared.dictate() } }
        }
    }
}

/// « Dicter » : pour Siri, Raccourcis, le bouton Action et le toucher au dos de l'iPhone.
struct Dictate: AppIntent {
    static var title: LocalizedStringResource = "Dicter"
    static var description = IntentDescription("Ouvre Open Flow et commence une dictée.")
    static var openAppWhenRun = true
    @MainActor func perform() async throws -> some IntentResult { Bridge.shared.dictate(); return .result() }
}

struct FlowShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(intent: Dictate(), phrases: ["Dicter avec \(.applicationName)", "Dictate with \(.applicationName)"], shortTitle: "Dicter", systemImageName: "mic.fill")
    }
}

struct Page: UIViewRepresentable {
    func makeUIView(context: Context) -> WKWebView {
        let c = WKWebViewConfiguration()
        c.setURLSchemeHandler(Site(), forURLScheme: "openflow-app")
        c.userContentController.add(Bridge.shared, name: "native")
        let w = WKWebView(frame: .zero, configuration: c)
        w.isOpaque = false
        w.backgroundColor = .clear
        w.scrollView.contentInsetAdjustmentBehavior = .never
        w.scrollView.bounces = false
        w.navigationDelegate = Bridge.shared
        Bridge.shared.page = w
        w.load(URLRequest(url: URL(string: "openflow-app://app/index.html")!))
        return w
    }
    func updateUIView(_ w: WKWebView, context: Context) {}
}

/// Les fichiers de l'interface, rangés dans l'application.
final class Site: NSObject, WKURLSchemeHandler {
    private let types = ["html": "text/html", "js": "text/javascript", "css": "text/css", "svg": "image/svg+xml", "png": "image/png", "webmanifest": "application/manifest+json"]
    func webView(_ w: WKWebView, start task: WKURLSchemeTask) {
        let url = task.request.url!
        let name = url.lastPathComponent
        guard let file = Bundle.main.url(forResource: name, withExtension: nil, subdirectory: "site"), let data = try? Data(contentsOf: file) else {
            return task.didFailWithError(URLError(.fileDoesNotExist))
        }
        let type = types[file.pathExtension] ?? "application/octet-stream"
        task.didReceive(HTTPURLResponse(url: url, statusCode: 200, httpVersion: nil, headerFields: ["Content-Type": "\(type); charset=utf-8", "Content-Length": "\(data.count)"])!)
        task.didReceive(data)
        task.didFinish()
    }
    func webView(_ w: WKWebView, stop task: WKURLSchemeTask) {}
}

/// Ce que la page demande à l'iPhone.
@MainActor
final class Bridge: NSObject, WKScriptMessageHandler, WKNavigationDelegate {
    static let shared = Bridge()
    weak var page: WKWebView?
    private let ear = Ear()
    private var loaded = false
    private var wanted = ProcessInfo.processInfo.arguments.contains("dictate")

    func dictate() { if loaded { tell("toggle", [:]) } else { wanted = true } }

    func webView(_ w: WKWebView, didFinish navigation: WKNavigation!) {
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.8) { self.loaded = true; if self.wanted { self.wanted = false; self.dictate() } }
    }
    /// Un lien vers l'extérieur s'ouvre dans Safari ; rien d'étranger n'est chargé ici.
    func webView(_ w: WKWebView, decidePolicyFor action: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        decisionHandler(action.request.url?.scheme == "openflow-app" ? .allow : .cancel)
    }

    private func tell(_ name: String, _ payload: [String: Any]) {
        page?.callAsyncJavaScript("nativeEvent(name, payload)", arguments: ["name": name, "payload": payload], in: nil, in: .page) { _ in }
    }
    private func reply(_ id: Int, _ value: Any = NSNull(), error: String? = nil) {
        page?.callAsyncJavaScript("nativeReply(id, value, error)", arguments: ["id": id, "value": value, "error": error ?? NSNull()], in: nil, in: .page) { _ in }
    }

    func userContentController(_ c: WKUserContentController, didReceive m: WKScriptMessage) {
        guard m.frameInfo.isMainFrame, let ask = m.body as? [String: Any], let id = ask["id"] as? Int, let name = ask["name"] as? String else { return }
        let text = ask["text"] as? String ?? ""
        switch name {
        case "start":
            Task {
                do {
                    try await ear.start(language: ask["lang"] as? String ?? "", voice: ask["voice"] as? Bool ?? false) { said, ended in self.tell("voice", ["text": said, "ended": ended]) }
                    reply(id)
                } catch { reply(id, error: error.localizedDescription) }
            }
        case "status": reply(id, ["level": ear.level])
        case "stop": reply(id, ear.stop())
        case "copy": UIPasteboard.general.string = text; reply(id)
        case "paste": reply(id, UIPasteboard.general.string ?? "")
        case "open": if let u = URL(string: ask["url"] as? String ?? ""), u.scheme == "https" { UIApplication.shared.open(u) }; reply(id)
        case "share":
            let sheet = UIActivityViewController(activityItems: [text], applicationActivities: nil)
            sheet.popoverPresentationController?.sourceView = page
            page?.window?.rootViewController?.present(sheet, animated: true)
            reply(id)
        case "fetch": Task { await fetch(id, ask) }
        default: reply(id, error: name)
        }
    }

    private func fetch(_ id: Int, _ ask: [String: Any]) async {
        guard let url = URL(string: ask["url"] as? String ?? ""), url.scheme == "https" else { return reply(id, error: "url") }
        var r = URLRequest(url: url, timeoutInterval: 40)
        r.httpMethod = ask["method"] as? String
        (ask["headers"] as? [String: String])?.forEach { r.setValue($1, forHTTPHeaderField: $0) }
        if let body = Data(base64Encoded: ask["body"] as? String ?? ""), !body.isEmpty { r.httpBody = body }
        do {
            let (data, answer) = try await URLSession.shared.data(for: r)
            reply(id, ["status": (answer as? HTTPURLResponse)?.statusCode ?? 0, "body": String(decoding: data, as: UTF8.self)])
        } catch { reply(id, error: error.localizedDescription) }
    }
}

/// Le micro : garde le son pour les moteurs, et le donne en même temps à la reconnaissance d'Apple.
final class Ear {
    private let engine = AVAudioEngine()
    private let lock = NSLock()
    private var pcm = Data()
    private var loud: Float = 0
    private var request: SFSpeechAudioBufferRecognitionRequest?
    private var task: SFSpeechRecognitionTask?
    private struct Refused: LocalizedError { var errorDescription: String? { "micro" } }

    var level: Float { lock.lock(); defer { lock.unlock() }; return loud }

    @MainActor
    func start(language: String, voice: Bool, heard: @escaping @MainActor (String, Bool) -> Void) async throws {
        guard await withCheckedContinuation({ c in AVAudioSession.sharedInstance().requestRecordPermission { c.resume(returning: $0) } }) else { throw Refused() }
        task?.cancel(); task = nil; request = nil
        lock.lock(); pcm = Data(); loud = 0; lock.unlock()
        let session = AVAudioSession.sharedInstance()
        try session.setCategory(.playAndRecord, mode: .measurement, options: [.duckOthers, .defaultToSpeaker, .allowBluetooth])
        try session.setActive(true, options: .notifyOthersOnDeactivation)
        var listening = false
        if voice, await withCheckedContinuation({ c in SFSpeechRecognizer.requestAuthorization { c.resume(returning: $0 == .authorized) } }) {
            listening = listen(language, heard)
        }
        if !listening { heard("", true) }
        let input = engine.inputNode
        let from = input.outputFormat(forBus: 0)
        guard from.sampleRate > 0, let to = AVAudioFormat(commonFormat: .pcmFormatInt16, sampleRate: 16_000, channels: 1, interleaved: true), let change = AVAudioConverter(from: from, to: to) else { throw Refused() }
        input.removeTap(onBus: 0)
        input.installTap(onBus: 0, bufferSize: 2048, format: from) { [weak self] sound, _ in
            guard let self else { return }
            self.request?.append(sound)
            guard let out = AVAudioPCMBuffer(pcmFormat: to, frameCapacity: AVAudioFrameCount(Double(sound.frameLength) * 16_000 / from.sampleRate) + 32) else { return }
            var given = false
            change.convert(to: out, error: nil) { _, status in
                if given { status.pointee = .noDataNow; return nil }
                given = true; status.pointee = .haveData; return sound
            }
            guard let samples = out.int16ChannelData?[0], out.frameLength > 0 else { return }
            let n = Int(out.frameLength)
            var sum: Float = 0
            for i in 0..<n { let v = Float(samples[i]) / 32_768; sum += v * v }
            self.lock.lock()
            self.pcm.append(UnsafeBufferPointer(start: samples, count: n))
            self.loud = max((sum / Float(n)).squareRoot(), self.loud * 0.9)
            self.lock.unlock()
        }
        engine.prepare()
        try engine.start()
    }

    @MainActor
    private func listen(_ language: String, _ heard: @escaping @MainActor (String, Bool) -> Void) -> Bool {
        guard let r = SFSpeechRecognizer(locale: language.isEmpty ? .current : Locale(identifier: language)) ?? SFSpeechRecognizer(), r.isAvailable else { return false }
        let ask = SFSpeechAudioBufferRecognitionRequest()
        ask.shouldReportPartialResults = true
        ask.addsPunctuation = true
        // Dans l'iPhone quand il sait le faire : rien ne sort, et aucune limite de durée.
        ask.requiresOnDeviceRecognition = r.supportsOnDeviceRecognition
        request = ask
        var done = "", last = ""
        task = r.recognitionTask(with: ask) { result, error in
            let now = result?.bestTranscription.formattedString ?? ""
            let over = error != nil || result?.isFinal == true
            Task { @MainActor in
                // Après une longue pause, iOS recommence parfois une phrase neuve : l'ancienne est gardée.
                if !now.isEmpty { if last.count > 12, now.count < last.count / 2 { done += last + " " }; last = now }
                heard((done + last).trimmingCharacters(in: .whitespaces), over)
            }
        }
        return true
    }

    func stop() -> [String: Any] {
        engine.inputNode.removeTap(onBus: 0)
        engine.stop()
        request?.endAudio()
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
        lock.lock(); let sound = pcm; pcm = Data(); loud = 0; lock.unlock()
        var out = Data("RIFF".utf8)
        func put<T: FixedWidthInteger>(_ v: T) { withUnsafeBytes(of: v.littleEndian) { out.append(contentsOf: $0) } }
        put(UInt32(36 + sound.count)); out.append(Data("WAVEfmt ".utf8)); put(UInt32(16)); put(UInt16(1)); put(UInt16(1)); put(UInt32(16_000)); put(UInt32(32_000)); put(UInt16(2)); put(UInt16(16))
        out.append(Data("data".utf8)); put(UInt32(sound.count)); out.append(sound)
        return ["wav": sound.isEmpty ? "" : out.base64EncodedString(), "seconds": Double(sound.count) / 32_000]
    }
}
