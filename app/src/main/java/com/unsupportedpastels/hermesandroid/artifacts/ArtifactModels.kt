package com.unsupportedpastels.hermesandroid.artifacts

/**
 * Artifact models live in the shared KMP core; these aliases keep existing
 * imports working. (Enum entries are referenced via these aliases — if a
 * call site needs a nested classifier, import the shared type directly.)
 */
typealias Artifact = com.unsupportedpastels.ariel.core.artifacts.Artifact
typealias ArtifactType = com.unsupportedpastels.ariel.core.artifacts.ArtifactType
typealias ArtifactOrigin = com.unsupportedpastels.ariel.core.artifacts.ArtifactOrigin
typealias ArtifactExtractionLimits = com.unsupportedpastels.ariel.core.artifacts.ArtifactExtractionLimits
