# Life Track — reglas de R8/ProGuard para el build release.
# R8 está DESACTIVADO (isMinifyEnabled = false). Para activarlo: cambia el flag en app/build.gradle.kts,
# compila `./gradlew :app:assembleRelease` y prueba en un teléfono: login, viaje, mapa familiar, SOS y sincronización offline.
# Room, WorkManager, Compose y OkHttp traen sus propias reglas de consumidor.

# Trazas legibles en los informes de fallos.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# OkHttp/Okio hacen referencia opcional a estas librerías; no están en el APK.
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Los WorkManager Workers se instancian por reflexión con (Context, WorkerParameters).
-keep class com.lifetrack.app.sync.** extends androidx.work.ListenableWorker { <init>(...); }

# Se leen/serializan campos por nombre en JSON: los excluimos del renombrado.
-keepclassmembers class com.lifetrack.app.account.FamilyLocation { *; }
-keepclassmembers class com.lifetrack.app.account.FamilySos { *; }
