import Foundation
import os
import AllThisShared

/// Memoria para recomendar el modelo de IA local (plan 3.7). Kotlin (LocalLlm.kt, `LlmAdvisor`) decide; aquí solo se mide.
/// `os_proc_available_memory()` dice cuánto le queda a esta app antes de que iOS la cierre (iOS 13+);
/// `ProcessInfo.physicalMemory`, la RAM del iPhone.
/// Fuentes: https://developer.apple.com/documentation/os/os_proc_available_memory
/// y https://developer.apple.com/documentation/foundation/processinfo/physicalmemory
final class AppleMemoryProbe: NSObject, MemoryProbe {
    func availableBytes() -> Int64 {
        Int64(os_proc_available_memory())
    }

    func physicalBytes() -> Int64 {
        Int64(clamping: ProcessInfo.processInfo.physicalMemory)
    }
}
