import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
  alias(libs.plugins.kotlin.multiplatform)
  alias(libs.plugins.android.kotlin.multiplatform.library)
  alias(libs.plugins.compose.multiplatform)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
}

// 화면 코드의 단일 사본: Android 앱과 데스크톱(Windows) 셸이 이 모듈을 그대로 쓴다.
// 여기에는 플랫폼 API를 두지 않는다 — 알림/서비스/파일 선택처럼 갈라지는 것은
// app(Android)·desktop 쪽에 두고, 이 모듈은 파라미터로만 받는다.
kotlin {
  jvmToolchain(17)

  androidLibrary {
    namespace = "com.unsupportedpastels.ariel.ui"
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
      implementation(project(":shared:ariel-gateway"))
      // 아이콘: JB 는 1.7.3 이 마지막 배포라 명시 좌표로 고정한다(벡터 데이터만 담긴 아티팩트).
      implementation("org.jetbrains.compose.material:material-icons-extended:1.7.3")
      implementation(libs.kotlinx.serialization.json)
      implementation(compose.runtime)
      implementation(compose.foundation)
      implementation(compose.ui)
      implementation(libs.compose.material3.jb)
    }
    commonTest.dependencies {
      implementation(libs.kotlin.test)
    }
    // dropUnlessResumed: 안드로이드에서만 화면 전환 중 재클릭을 막는다.
    androidMain.dependencies {
      implementation(libs.androidx.lifecycle.runtime.compose)
    }
    // 데스크톱에서도 같은 화면이 실제로 그려지는지 확인한다 (폰 로보렉트릭 테스트의 대응물).
    val desktopTest by getting {
      dependencies {
        // compose.uiTest 접근자는 experimental 이라 좌표로 직접 지정한다.
        implementation("org.jetbrains.compose.ui:ui-test:${libs.versions.composeMultiplatform.get()}")
        implementation(compose.desktop.currentOs)
      }
    }
  }
}