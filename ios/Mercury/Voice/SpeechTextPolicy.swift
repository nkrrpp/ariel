import Foundation
import ArielCore

/// Speech sanitisation is a shared decision (`ArielCore.SpeechTextPolicy`,
/// the desktop `sanitizeTextForSpeech` port). Callers must still pass
/// assistant-message text only.
enum SpeechTextPolicy {
    static let maxInputCharacters = SpeechSynthesisRequestPolicy.maxTextCharacters

    static func sanitize(_ source: String) -> String {
        ArielCore.SpeechTextPolicy.shared.sanitize(text: source, maxInputChars: Int32(maxInputCharacters))
    }
}
