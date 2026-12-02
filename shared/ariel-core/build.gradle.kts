plugins {
  alias(libs.plugins.kotlin.multiplatform)
  alias(libs.plugins.android.kotlin.multiplatform.library)
  // 세션 행 모델(DurableSessionId/ProjectId)이 여기 살고 @Serializable 이라 플러그인이 필요하다.
  alias(libs.plugins.kotlin.serialization)
}

// Apple targets link only on macOS, and merely configuring them pulls the
// Kotlin/Native toolchain. Android-only contributors and Linux CI skip them;
// override with -Pmercury.enableAppleTargets=true|false.
val appleTargetsEnabled =
  providers.gradleProperty("mercury.enableAppleTargets").map { it.toBoolean() }
    .orElse(providers.systemProperty("os.name").map { it.startsWith("Mac") })
    .getOrElse(false)

kotlin {
  jvmToolchain(17)

  androidLibrary {
    namespace = "com.unsupportedpastels.ariel.core"
    compileSdk = 37
    minSdk = 29
    withHostTestBuilder {}
  }

  // 데스크톱(Windows/Linux/macOS) 셸이 같은 코어를 그대로 쓰기 위한 타깃.
  // commonMain 에는 android/java import 가 0건이라 추가 비용은 의존성뿐이다.
  jvm("desktop") {
    compilerOptions {
      jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
  }

  if (appleTargetsEnabled) {
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
      target.binaries.framework {
        baseName = "ArielCore"
        // Static keeps extension consumers (MercuryShare) simple: no embed
        // step, no duplicated dylib across the app group's processes.
        isStatic = true
      }
    }
  }

  sourceSets {
    androidMain.dependencies {
      implementation(libs.cryptography.provider.jdk)
      implementation(libs.bcprov)
    }
    // 커스텀 타깃 이름("desktop")에는 타입세이프 접근자가 생성되지 않는다 — 이름으로 조회한다.
    getByName("desktopMain").dependencies {
      implementation(libs.cryptography.provider.jdk)
      implementation(libs.bcprov)
    }
    commonMain.dependencies {
      implementation(libs.cryptography.core)
      implementation(libs.cryptography.random)
      implementation(libs.kotlinx.serialization.json)
    }
    if (appleTargetsEnabled) {
      iosMain.dependencies {
        implementation(libs.cryptography.provider.cryptokit)
      }
    }
    commonTest.dependencies {
      implementation(libs.kotlin.test)
    }
  }
}
