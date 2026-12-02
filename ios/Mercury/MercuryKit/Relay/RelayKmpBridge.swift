import Foundation
import ArielCore

// MARK: - Byte bridge

extension Data {
    var relayKotlinBytes: KotlinByteArray {
        let result = KotlinByteArray(size: Int32(count))
        for (index, byte) in enumerated() {
            result.set(index: Int32(index), value: Int8(bitPattern: byte))
        }
        return result
    }
}

extension KotlinByteArray {
    var relayData: Data {
        Data((0..<Int(size)).map { index in
            UInt8(bitPattern: get(index: Int32(index)))
        })
    }
}

// MARK: - Shared protocol facade

enum RelayProtocolPolicy {
    static let scheme = ArielCore.RelayProtocolPolicy.shared.scheme
    static let protocolMajor = Int(ArielCore.RelayProtocolPolicy.shared.protocolMajor)
    static let installationIDBytes = Int(ArielCore.RelayProtocolPolicy.shared.installationIdBytes)
    static let hostPublicKeyBytes = Int(ArielCore.RelayProtocolPolicy.shared.hostPublicKeyBytes)
    static let capabilityBytes = Int(ArielCore.RelayProtocolPolicy.shared.capabilityBytes)
    static let deviceIDBytes = Int(ArielCore.RelayProtocolPolicy.shared.deviceIdBytes)
    static let maxQRPayloadBytes = Int(ArielCore.RelayProtocolPolicy.shared.maxQrPayloadBytes)
    static let maxOriginCharacters = Int(ArielCore.RelayProtocolPolicy.shared.maxOriginCharacters)
    static let maxEnvelopeBytes = Int(ArielCore.RelayProtocolPolicy.shared.maxEnvelopeBytes)
    static let maxProfileCharacters = Int(ArielCore.RelayProtocolPolicy.shared.maxProfileCharacters)
    static let maxExpirySkewSeconds = ArielCore.RelayProtocolPolicy.shared.maxExpirySkewSeconds
    static let fingerprintHexCharacters = Int(ArielCore.RelayProtocolPolicy.shared.fingerprintHexCharacters)
}

enum RelayProtocolError: Error, Equatable {
    case malformedPayload
    case unsupportedScheme
    case unsupportedVersion
    case missingRelayOrigin
    case expiredOffer
    case invalidEnvelope

    fileprivate init(_ failure: ArielCore.RelayProtocolFailure) {
        switch failure {
        case .unsupportedscheme: self = .unsupportedScheme
        case .unsupportedversion: self = .unsupportedVersion
        case .missingrelayorigin: self = .missingRelayOrigin
        case .expiredoffer: self = .expiredOffer
        case .invalidenvelope: self = .invalidEnvelope
        default: self = .malformedPayload
        }
    }
}

enum RelayBase64 {
    static func decodeExact(_ text: String, count: Int) -> Data? {
        ArielCore.RelayBase64.shared.decodeExact(text: text, count: Int32(count))?.relayData
    }

    static func urlSafeEncode(_ data: Data) -> String {
        ArielCore.RelayBase64.shared.urlSafeEncode(data: data.relayKotlinBytes)
    }

    static func urlSafeDecodeExact(_ text: String, count: Int) -> Data? {
        ArielCore.RelayBase64.shared.urlSafeDecodeExact(text: text, count: Int32(count))?.relayData
    }
}

struct RelayPairingPayload {
    let relayOrigin: String
    let installationID: Data
    let hostPublicKey: Data
    let capability: Data
    let expiresAtEpochSeconds: Int64
    let pairingRoutingToken: String?

    static func parse(_ text: String, now: Date = Date()) throws -> RelayPairingPayload {
        let epoch = Int64(now.timeIntervalSince1970)
        if let failure = ArielCore.RelayPairingPayload.companion.parseFailure(
            text: text,
            nowEpochSeconds: epoch
        ) {
            throw RelayProtocolError(failure)
        }
        let core = try ArielCore.RelayPairingPayload.companion.parse(
            text: text,
            nowEpochSeconds: epoch
        )
        return RelayPairingPayload(
            relayOrigin: core.relayOrigin,
            installationID: core.installationId.relayData,
            hostPublicKey: core.hostPublicKey.relayData,
            capability: core.capability.relayData,
            expiresAtEpochSeconds: core.expiresAtEpochSeconds,
            pairingRoutingToken: core.pairingRoutingToken
        )
    }

    static func normalizeOrigin(_ origin: String) -> String? {
        ArielCore.RelayPairingPayload.companion.normalizeOrigin(origin: origin)
    }

    var deviceSocketURL: String? {
        Self.deviceSocketURL(relayOrigin: relayOrigin, installationID: installationID)
    }

    static func deviceSocketURL(relayOrigin: String, installationID: Data) -> String? {
        ArielCore.RelayPairingPayload.companion.deviceSocketUrl(
            relayOrigin: relayOrigin,
            installationId: installationID.relayKotlinBytes
        )
    }
}

struct RelayPairingAcknowledgement {
    let deviceID: String
    let relayRoutingToken: String?
}

enum RelayPairingAck {
    static func parse(_ plaintext: Data) throws -> String {
        try parseEnvelope(plaintext).deviceID
    }

    static func parseEnvelope(_ plaintext: Data) throws -> RelayPairingAcknowledgement {
        do {
            let core = try ArielCore.RelayPairingAck.shared.parseEnvelope(
                plaintext: plaintext.relayKotlinBytes
            )
            return RelayPairingAcknowledgement(
                deviceID: core.deviceId,
                relayRoutingToken: core.relayRoutingToken
            )
        } catch {
            throw RelayProtocolError.invalidEnvelope
        }
    }
}

enum RelayApprovalProbeResult {
    case approved
    case rejected
    case ignore
}

enum RelayApprovalProbe {
    static func evaluateGatewayPing(_ text: String) -> RelayApprovalProbeResult {
        switch ArielCore.RelayApprovalProbe.shared.evaluateGatewayPing(text: text) {
        case .approved: return .approved
        case .ignore: return .ignore
        default: return .rejected
        }
    }

    static func isSuccessfulGatewayPing(_ text: String) -> Bool {
        ArielCore.RelayApprovalProbe.shared.isSuccessfulGatewayPing(text: text)
    }
}

enum RelayAdmissionEnvelope {
    static func controllerOpen(
        deviceID: String,
        profile: String,
        resumeCursor: Int64? = nil,
        recoveryVersion: Int32? = nil,
        channel: String? = nil,
        deviceName: String? = nil
    ) throws -> Data {
        do {
            return try ArielCore.RelayAdmissionEnvelope.shared.controllerOpen(
                deviceId: deviceID,
                profile: profile,
                resumeCursor: resumeCursor.map(KotlinLong.init(value:)),
                recoveryVersion: recoveryVersion.map(KotlinInt.init(value:)),
                channel: channel,
                deviceName: deviceName
            ).relayData
        } catch {
            throw RelayProtocolError.invalidEnvelope
        }
    }

    /// Deterministic lease channel for one session key (shared with Android).
    static func channelForSession(_ sessionKey: String) -> String {
        ArielCore.RelayAdmissionEnvelope.shared.channelForSession(sessionKey: sessionKey)
    }
}

enum RelayFingerprint {
    static func shortAuthenticationString(channelBinding: Data) -> String {
        ArielCore.RelayFingerprint.shared.shortAuthenticationString(
            crypto: ArielCore.RelayPlatformCrypto.shared,
            channelBinding: channelBinding.relayKotlinBytes
        )
    }
}

// MARK: - Shared framing facade

enum RelayFraming {
    static let magic: [UInt8] = [0x4D, 0x52]
    static let protocolVersion = Int(ArielCore.RelayFraming.shared.protocolVersion)
    static let kindHermesBytes = Int(ArielCore.RelayFraming.shared.kindHermesBytes)
    static let channelIDSize = Int(ArielCore.RelayFraming.shared.channelIdSize)
    static let messageIDSize = Int(ArielCore.RelayFraming.shared.messageIdSize)
    static let headerSize = Int(ArielCore.RelayFraming.shared.headerSize)
    static let maxNoisePlaintextBytes = Int(ArielCore.RelayFraming.shared.maxNoisePlaintextBytes)
    static let maxPayloadBytes = Int(ArielCore.RelayFraming.shared.maxPayloadBytes)
    static let maxLogicalMessageBytes = Int(ArielCore.RelayFraming.shared.maxLogicalMessageBytes)
    static let maxFragmentCount = Int(ArielCore.RelayFraming.shared.maxFragmentCount)

    struct DecodeError: Error, Equatable {
        let reason: String
    }

    struct Frame: Equatable {
        let channelID: Data
        let messageID: Data
        let fragmentIndex: Int
        let fragmentCount: Int
        let logicalLength: Int
        let payload: Data
    }

    static func canonicalFragmentCount(logicalLength: Int) -> Int {
        Int(ArielCore.RelayFraming.shared.canonicalFragmentCount(logicalLength: Int32(logicalLength)))
    }

    static func encodeMessage(channelID: Data, messageID: Data, payload: Data) throws -> [Data] {
        do {
            return try ArielCore.RelayFraming.shared.encodeMessage(
                channelId: channelID.relayKotlinBytes,
                messageId: messageID.relayKotlinBytes,
                payload: payload.relayKotlinBytes
            ).map(\.relayData)
        } catch {
            throw DecodeError(reason: "frame encoding failed")
        }
    }

    static func decodeRecord(_ record: Data) throws -> Frame {
        if let reason = ArielCore.RelayFraming.shared.decodeFailureReason(
            record: record.relayKotlinBytes
        ) {
            throw DecodeError(reason: reason)
        }
        do {
            let frame = try ArielCore.RelayFraming.shared.decodeRecord(
                record: record.relayKotlinBytes
            )
            return Frame(
                channelID: frame.channelId.relayData,
                messageID: frame.messageId.relayData,
                fragmentIndex: Int(frame.fragmentIndex),
                fragmentCount: Int(frame.fragmentCount),
                logicalLength: Int(frame.logicalLength),
                payload: frame.payload.relayData
            )
        } catch {
            throw DecodeError(reason: "frame decoding failed")
        }
    }
}

final class RelayFrameReassembler {
    private let core: ArielCore.RelayFrameReassembler

    init(channelID: Data? = nil) {
        core = ArielCore.RelayFrameReassembler(
            expectedChannelId: channelID?.relayKotlinBytes
        )
    }

    var inProgress: Bool { core.inProgress }

    func reset() { core.reset() }

    func push(_ record: Data) throws -> Data? {
        do {
            return try core.push(record: record.relayKotlinBytes)?.relayData
        } catch {
            throw RelayFraming.DecodeError(reason: "frame reassembly failed")
        }
    }
}

// MARK: - Shared Noise facade

struct RelaySecureChannelError: Error, Equatable {
    let reason: String

    static let authenticationFailed = RelaySecureChannelError(reason: "authentication_failed")
    static let channelClosed = RelaySecureChannelError(reason: "channel_closed")
    static let handshakeNotFinished = RelaySecureChannelError(reason: "handshake_not_finished")
    static let plaintextLimit = RelaySecureChannelError(reason: "plaintext_limit")
    static let ciphertextLimit = RelaySecureChannelError(reason: "ciphertext_limit")
    static let transportFailed = RelaySecureChannelError(reason: "transport_failed")
}

enum RelaySecureChannelPolicy {
    static let keyBytes = Int(ArielCore.RelaySecureChannelPolicy.shared.keyBytes)
    static let pairingCapabilityBytes = Int(ArielCore.RelaySecureChannelPolicy.shared.pairingCapabilityBytes)
    static let maxCiphertextRecordBytes = Int(ArielCore.RelaySecureChannelPolicy.shared.maxCiphertextRecordBytes)
    static let maxPlaintextRecordBytes = Int(ArielCore.RelaySecureChannelPolicy.shared.maxPlaintextRecordBytes)
    static let protocolName = ArielCore.RelaySecureChannelPolicy.shared.protocolName
    static let prologuePrefix: [UInt8] = Array("mercury-relay/v1".utf8) + [0]
}

final class RelaySecureChannel {
    private let core: ArielCore.RelaySecureChannel

    var isInitiator: Bool { core.isInitiator }
    var closed: Bool { core.closed }
    var handshakeFinished: Bool { core.handshakeFinished }

    convenience init(
        initiatorStaticPrivateKey: Data,
        installationID: Data,
        hostStaticPublicKey: Data
    ) throws {
        try self.init(
            isInitiator: true,
            staticPrivateKey: initiatorStaticPrivateKey,
            installationID: installationID,
            remoteStaticPublicKey: hostStaticPublicKey,
            deterministicEphemeralPrivateKey: nil
        )
    }

    init(
        isInitiator: Bool,
        staticPrivateKey: Data,
        installationID: Data,
        remoteStaticPublicKey: Data?,
        deterministicEphemeralPrivateKey: Data?
    ) throws {
        do {
            core = try ArielCore.RelaySecureChannel(
                crypto: ArielCore.RelayPlatformCrypto.shared,
                isInitiator: isInitiator,
                staticPrivateKey: staticPrivateKey.relayKotlinBytes,
                installationId: installationID.relayKotlinBytes,
                remoteStaticPublicKey: remoteStaticPublicKey?.relayKotlinBytes,
                deterministicEphemeralPrivateKey: deterministicEphemeralPrivateKey?.relayKotlinBytes
            )
        } catch {
            throw RelaySecureChannelError.authenticationFailed
        }
    }

    var channelBinding: Data {
        get throws {
            guard core.handshakeFinished else { throw RelaySecureChannelError.handshakeNotFinished }
            return core.channelBinding.relayData
        }
    }

    var remoteStaticPublic: Data {
        get throws {
            guard core.handshakeFinished else { throw RelaySecureChannelError.handshakeNotFinished }
            return core.remoteStaticPublicKey.relayData
        }
    }

    func close() { core.close() }

    func writeHandshake(payload: Data = Data()) throws -> Data {
        guard !closed else { throw RelaySecureChannelError.channelClosed }
        do {
            return try core.writeHandshake(payload: payload.relayKotlinBytes).relayData
        } catch {
            throw RelaySecureChannelError.authenticationFailed
        }
    }

    func readHandshake(_ message: Data) throws -> Data {
        guard !closed else { throw RelaySecureChannelError.channelClosed }
        do {
            return try core.readHandshake(message: message.relayKotlinBytes).relayData
        } catch {
            throw RelaySecureChannelError.authenticationFailed
        }
    }

    func encrypt(_ plaintext: Data) throws -> Data {
        guard !closed else { throw RelaySecureChannelError.channelClosed }
        guard handshakeFinished else { throw RelaySecureChannelError.handshakeNotFinished }
        guard plaintext.count <= RelaySecureChannelPolicy.maxPlaintextRecordBytes else {
            throw RelaySecureChannelError.plaintextLimit
        }
        do {
            return try core.encrypt(plaintext: plaintext.relayKotlinBytes).relayData
        } catch {
            throw RelaySecureChannelError.transportFailed
        }
    }

    func decrypt(_ ciphertext: Data) throws -> Data {
        guard !closed else { throw RelaySecureChannelError.channelClosed }
        guard handshakeFinished else { throw RelaySecureChannelError.handshakeNotFinished }
        guard ciphertext.count >= 16,
              ciphertext.count <= RelaySecureChannelPolicy.maxCiphertextRecordBytes
        else { throw RelaySecureChannelError.ciphertextLimit }
        do {
            return try core.decrypt(ciphertext: ciphertext.relayKotlinBytes).relayData
        } catch {
            throw RelaySecureChannelError.transportFailed
        }
    }

    static func publicKey(forPrivateKey privateKey: Data) throws -> Data {
        guard privateKey.count == RelaySecureChannelPolicy.keyBytes else {
            throw RelaySecureChannelError.authenticationFailed
        }
        return ArielCore.RelayPlatformCrypto.shared.x25519PublicKey(
            privateKey: privateKey.relayKotlinBytes
        ).relayData
    }
}
