@file:OptIn(dev.whyoleg.cryptography.CryptographyProviderApi::class)

package com.unsupportedpastels.ariel.core.relay

import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.providers.jdk.JDK
import org.bouncycastle.jce.provider.BouncyCastleProvider

// Android actual 과 같은 구성(JDK provider + BouncyCastle)을 쓴다 — 데스크톱과 폰이
// 같은 알고리즘 집합으로 relay 페이로드를 처리해야 한쪽에서 만든 키를 다른 쪽이 읽는다.
actual val relayCryptographyProvider: CryptographyProvider =
    CryptographyProvider.JDK(BouncyCastleProvider())
