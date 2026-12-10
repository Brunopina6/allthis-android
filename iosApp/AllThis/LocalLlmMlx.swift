import Foundation
import UIKit
import AllThisShared
import MLX
import MLXLLM
import MLXLMCommon
import Tokenizers

/// IA local del iPhone con MLX Swift (paquete mlx-swift-lm 3.33.0). La parte Kotlin (LocalLlm.kt) descarga el modelo,
/// comprueba el SHA-256 de cada archivo y decide cuándo cargarlo, generar o liberarlo; aquí solo se carga la carpeta ya
/// comprobada y se genera texto. Nada sale del teléfono. Los avisos a Kotlin pueden ir desde cualquier hilo
/// (Kotlin los pasa al hilo principal).
final class MlxLocalLlm: NSObject, LocalLlmEngine {
    private let lock = NSLock()
    private var container: ModelContainer?
    private var loadTask: Task<Void, Never>?
    private var genTask: Task<Void, Never>?

    override init() {
        super.init()
        // Al arrancar no se toca MLX (ni Metal): solo se escucha el aviso de memoria. Todo lo demás, al cargar.
        NotificationCenter.default.addObserver(
            self, selector: #selector(memoryWarning),
            name: UIApplication.didReceiveMemoryWarningNotification, object: nil)
    }

    @objc private func memoryWarning() {
        if !isLoaded() { return }
        unload()
        LocalLlmBridge.shared.memoryWarning()
    }

    func isLoaded() -> Bool {
        lock.lock(); defer { lock.unlock() }
        return container != nil
    }

    func load(directory: String, done: @escaping (String?) -> Void) {
        lock.lock()
        if container != nil { lock.unlock(); done(nil); return }
        loadTask?.cancel()
        lock.unlock()
        let url = URL(fileURLWithPath: directory, isDirectory: true)
        let task = Task.detached(priority: .userInitiated) { [weak self] in
            do {
                // Caché de búferes de MLX pequeña: menos memoria a cambio de algo de velocidad (sin el permiso de memoria
                // ampliada, iOS cierra la app si se pasa).
                MLX.Memory.cacheLimit = 32 * 1024 * 1024
                let c = try await LLMModelFactory.shared.loadContainer(from: url, using: TransformersTokenizerLoader())
                if Task.isCancelled { done("cancelada"); return }
                guard let self else { done("cancelada"); return }
                self.lock.lock(); self.container = c; self.lock.unlock()
                done(nil)
            } catch {
                done("No se pudo cargar el modelo: \(error.localizedDescription)")
            }
        }
        lock.lock(); loadTask = task; lock.unlock()
    }

    func generate(system: String, prompt: String, maxTokens: Int32, onToken: @escaping (String) -> Void, done: @escaping (String?) -> Void) {
        lock.lock()
        guard let c = container else { lock.unlock(); done("El modelo no está cargado."); return }
        genTask?.cancel()
        lock.unlock()
        let limit = Int(maxTokens)
        let task = Task.detached(priority: .userInitiated) {
            do {
                // Qwen3: sin «pensar» (enable_thinking = false en su plantilla), como en Android: responde antes.
                let input = UserInput(chat: [.system(system), .user(prompt)], additionalContext: ["enable_thinking": false])
                let prepared = try await c.prepare(input: input)
                var parameters = GenerateParameters(maxTokens: limit, temperature: 0.3, topP: 0.9)
                // Plan 3.7: caché de atención acotada (4096 posiciones) para que el modelo de 1,7B no crezca sin límite en memoria.
                parameters.maxKVSize = 4096
                let stream = try await c.generate(input: prepared, parameters: parameters)
                for await event in stream {
                    if Task.isCancelled { break }
                    if case .chunk(let text) = event { onToken(text) }
                }
                MLX.Memory.clearCache()
                done(Task.isCancelled ? "cancelada" : nil)
            } catch {
                done("La IA no pudo responder: \(error.localizedDescription)")
            }
        }
        lock.lock(); genTask = task; lock.unlock()
    }

    func cancel() {
        lock.lock()
        let g = genTask, l = loadTask
        genTask = nil; loadTask = nil
        lock.unlock()
        g?.cancel()
        l?.cancel()
    }

    func unload() {
        cancel()
        lock.lock(); container = nil; lock.unlock()
        MLX.Memory.clearCache()
    }
}

/// Carga el tokenizador de la carpeta del modelo con swift-transformers (lo mismo que hace la macro
/// `#huggingFaceTokenizerLoader()` de mlx-swift-lm, escrito a mano para no necesitar macros).
struct TransformersTokenizerLoader: MLXLMCommon.TokenizerLoader {
    func load(from directory: URL) async throws -> any MLXLMCommon.Tokenizer {
        let upstream = try await AutoTokenizer.from(modelFolder: directory)
        return TransformersTokenizerBridge(upstream)
    }
}

/// Adapta el tokenizador de swift-transformers al protocolo de mlx-swift-lm.
struct TransformersTokenizerBridge: MLXLMCommon.Tokenizer {
    private let upstream: any Tokenizers.Tokenizer

    init(_ upstream: any Tokenizers.Tokenizer) {
        self.upstream = upstream
    }

    func encode(text: String, addSpecialTokens: Bool) -> [Int] {
        upstream.encode(text: text, addSpecialTokens: addSpecialTokens)
    }

    func decode(tokenIds: [Int], skipSpecialTokens: Bool) -> String {
        upstream.decode(tokens: tokenIds, skipSpecialTokens: skipSpecialTokens)
    }

    func convertTokenToId(_ token: String) -> Int? {
        upstream.convertTokenToId(token)
    }

    func convertIdToToken(_ id: Int) -> String? {
        upstream.convertIdToToken(id)
    }

    var bosToken: String? { upstream.bosToken }
    var eosToken: String? { upstream.eosToken }
    var unknownToken: String? { upstream.unknownToken }

    func applyChatTemplate(
        messages: [[String: any Sendable]],
        tools: [[String: any Sendable]]?,
        additionalContext: [String: any Sendable]?
    ) throws -> [Int] {
        do {
            return try upstream.applyChatTemplate(messages: messages, tools: tools, additionalContext: additionalContext)
        } catch Tokenizers.TokenizerError.missingChatTemplate {
            throw MLXLMCommon.TokenizerError.missingChatTemplate
        }
    }
}
