import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
  alias(libs.plugins.kotlin.multiplatform)
  alias(libs.plugins.android.kotlin.multiplatform.library)
  alias(libs.plugins.kotlin.serialization)
}

// 전송/게이트웨이 계층의 단일 사본. 원래 :app 안에 있던 코드를 그대로 옮겼고
// 패키지 이름을 유지해 호출부를 건드리지 않는다. 플랫폼 API(토큰 저장소, HTTP 엔진,
// 브라우저 로그인)는 여기 두지 않는다 — 그건 app/desktop 이 조립해서 넣는다.
kotlin {
  jvmToolchain(17)

  androidLibrary {
    namespace = "com.unsupportedpastels.ariel.gateway"
    compileSdk = 37
    minSdk = 29
    withHostTestBuilder {}
  }

  jvm("desktop") {
    compilerOptions {
      jvmTarget.set(JvmTarget.JVM_17)
    }
  }

  sourceSets {
    commonMain.dependencies {
      implementation(project(":shared:ariel-core"))
      implementation(project(":shared:ariel-ui"))
      implementation(libs.kotlinx.serialization.json)
      implementation(libs.kotlinx.coroutines.core)
      implementation(libs.ktor.client.core)
      implementation(libs.ktor.client.websockets)
    }
    commonTest.dependencies {
      implementation(libs.kotlin.test)
    }
  }
}
