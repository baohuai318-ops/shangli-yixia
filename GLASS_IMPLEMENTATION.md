# GlassBackdrop implementation notes

Native Android UI, original Java / AGSL implementation; no third-party source,
binary package, dependency, or assets copied. Research reference only:
- QmDeve/AndroidLiquidGlassView, MIT, core 1.1.0:
  https://github.com/QmDeve/AndroidLiquidGlassView
  https://central.sonatype.com/artifact/com.qmdeve.liquidglass/core
  Upstream documentation recommends a Java 21+, Gradle-based library and has
  additional dependencies, so it is not directly included in this Java 17
  plain-javac APK.
- Android AGSL RuntimeShader official APIs:
  https://developer.android.com/develop/ui/views/graphics/agsl/using-agsl
  https://developer.android.com/reference/android/graphics/RuntimeShader

GlassBackdrop is an isolated View, taking an explicit view behind the overlay.
It samples only that visible view into a padded, temporary in-memory bitmap
(never written to disk or sent anywhere). A GPU shader applies a weighted
blur, edge-local rounded-box normal/refraction, subtle chromatic separation,
soft directional specular rim, and neutral/red tint. API 33+ and hardware
canvas are needed for the full refraction; unsupported devices use a legible
non-refracting capsule. It cannot sample protected surface/video layers.
Only compile verification was performed in this task; actual GPU rendering,
scroll alignment, motion quality and readability must be inspected on a
device/emulator before calling it visually validated.
