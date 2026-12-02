import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
  alias(libs.plugins.kotlin.jvm)
  alias(libs.plugins.compose.multiplatform)
  alias(libs.plugins.compose.compiler)
}

// Windows/Linux/macOS 셸. 화면은 :shared:ariel-ui 에서 그대로 가져다 쓴다 —
// 이 모듈에는 플랫폼에 붙는 코드(창, 트레이, 파일 선택)만 둔다.
kotlin {
  jvmToolchain(17)
}

dependencies {
  implementation(project(":shared:ariel-core"))
  implementation(project(":shared:ariel-ui"))
  implementation(project(":shared:ariel-gateway"))
  implementation(libs.ktor.client.core)
  implementation(libs.ktor.client.cio)
  implementation(libs.ktor.client.websockets)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.kotlinx.serialization.json)
  implementation(compose.desktop.currentOs)
  implementation(libs.compose.material3.jb)
}

compose.desktop {
  application {
    mainClass = "com.unsupportedpastels.ariel.desktop.MainKt"

    nativeDistributions {
      targetFormats(TargetFormat.Msi, TargetFormat.Dmg, TargetFormat.Deb)
      packageName = "ariel"
      packageVersion = "1.0.0"
      description = "ariel for desktop"
    }
  }
}
