package com.unsupportedpastels.hermesandroid.attachment

/**
 * The attachment policy now lives in the shared KMP core (Phase 1 of
 * AGENTS.md cross-platform rule) so Android and iOS decide identically.
 * These aliases keep existing call sites and imports unchanged; byte
 * streaming stays platform-local in [AttachmentIo].
 */
typealias AttachmentPolicy = com.unsupportedpastels.ariel.core.attachment.AttachmentPolicy
typealias AttachmentCandidate = com.unsupportedpastels.ariel.core.attachment.AttachmentCandidate
typealias AttachmentKind = com.unsupportedpastels.ariel.core.attachment.AttachmentKind
typealias AttachmentTooLargeException = com.unsupportedpastels.ariel.core.attachment.AttachmentTooLargeException
typealias StagedAttachments = com.unsupportedpastels.ariel.core.attachment.StagedAttachments
