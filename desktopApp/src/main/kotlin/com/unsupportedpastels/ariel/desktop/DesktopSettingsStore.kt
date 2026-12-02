package com.unsupportedpastels.ariel.desktop

import java.io.File

/**
 * 데스크톱 설정은 환경변수보다 파일이 낫다 — Windows 앱은 바로가기로 실행되므로
 * 매번 ARIEL_* 를 세팅할 수 없다. 위치는 %APPDATA%\ariel / ~/.config/ariel 아래.
 */
internal object DesktopSettingsStore {
  private val home: File
    get() = System.getenv("APPDATA")?.takeIf(String::isNotBlank)?.let(::File)
      ?: File(System.getProperty("user.home"), ".config")

  private val file: File
    get() = File(File(home, "ariel"), "settings.properties")

  fun load(): DesktopSettings {
    val fromFile = runCatching {
      val properties = java.util.Properties()
      val target = file
      if (target.isFile) target.inputStream().use(properties::load)
      DesktopSettings(
        server = properties.getProperty("server")?.takeIf(String::isNotBlank),
        token = properties.getProperty("token")?.takeIf(String::isNotBlank),
        profile = properties.getProperty("profile")?.takeIf(String::isNotBlank) ?: "default",
      )
    }.getOrNull()

    // 환경변수는 파일보다 우선한다(개발 중 임시 지정용).
    val environment = DesktopSettings.fromEnvironment()
    return DesktopSettings(
      server = environment.server ?: fromFile?.server,
      token = environment.token ?: fromFile?.token,
      profile = environment.profile,
    )
  }

  fun save(settings: DesktopSettings) {
    runCatching {
      val dir = file.parentFile
      dir.mkdirs()
      val properties = java.util.Properties()
      settings.server?.let { properties.setProperty("server", it) }
      settings.token?.let { properties.setProperty("token", it) }
      properties.setProperty("profile", settings.profile)
      file.outputStream().use { properties.store(it, "ariel desktop settings") }
    }
  }
}
