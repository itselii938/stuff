# ==============================================================================
# Stuff (com.yilai.stuff) — R8 / ProGuard Keep Rules
# ==============================================================================

-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,Exceptions,JavascriptInterface
-keepattributes SourceFile,LineNumberTable

# --- Core Android & Stuff Host / Mini-App Entry Points ---
-keep class com.yilai.stuff.** { *; }
-keep class com.eli.screentime.ScreenTimeApp { *; }
-keep class * extends android.app.Activity { *; }
-keep class * extends android.app.Service { *; }
-keep class * extends android.content.BroadcastReceiver { *; }
-keep class * extends android.content.ContentProvider { *; }
-keep class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}
-keep class * extends androidx.lifecycle.AndroidViewModel {
    <init>(...);
}

# --- WorkManager Workers ---
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class * extends androidx.work.Worker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# --- JNI / Native Methods (ShallowSeek llama.cpp, LiteRT-LM, Particles, libGDX) ---
-keepclasseswithmembernames class * {
    native <methods>;
}
-keep class com.yilai.ai.data.local.LlamaBridge { *; }
-keep class com.yilai.ai.data.local.LlamaBridge$* { *; }
-keep class com.yilai.ai.data.local.LlamaModelInfo { *; }
-keep class com.eli.cpp.** { *; }
-keep class com.google.ai.edge.litertlm.** { *; }

# --- AIDL (ShallowSeek <-> Worker Peer Inference) ---
-keep class com.yilai.ai.peer.** { *; }

# --- Room Databases & Entities (Clock, Lan) ---
-keepclassmembers class * extends androidx.room.RoomDatabase {
    <init>();
}
-keep class com.eli.lan.data.db.** { *; }
-keep class com.eli.clock.data.** { *; }

# --- Lan WebView JavascriptInterface & WebKit ---
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.eli.lan.engine.download.BlobDownloadInterface { *; }
-keep class androidx.webkit.** { *; }

# --- TowerDefense (libGDX) ---
-dontwarn android.app.**
-dontwarn com.badlogic.gdx.backends.android.AndroidFragmentApplication
-dontwarn com.badlogic.gdx.utils.GdxBuild
-dontwarn com.badlogic.gdx.physics.box2d.utils.Box2DBuild
-dontwarn com.badlogic.gdx.jnigen.BuildTarget*
-dontwarn com.badlogic.gdx.graphics.g2d.freetype.FreetypeBuild
-keep class com.badlogic.gdx.** { *; }
-keep class com.eli.towerdefense.** { *; }
-keep class com.eli.towerdefense.core.** { *; }
-keep class space.earlygrey.shapedrawer.** { *; }
-keep class com.eli.hotspot.** { *; }

# --- Kotlinx Serialization (ShallowSeek, Revenge) ---
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.yilai.ai.**$$serializer { *; }
-keep,includedescriptorclasses class com.eli.revenge.**$$serializer { *; }
-keep,includedescriptorclasses class com.eli.che1.shared.**$$serializer { *; }
-keep,includedescriptorclasses class com.eli.sms.**$$serializer { *; }
-keep,includedescriptorclasses class com.eli.notes.**$$serializer { *; }
-keepclassmembers class com.yilai.ai.** {
    *** Companion;
}
-keepclassmembers class com.eli.revenge.** {
    *** Companion;
}
-keepclassmembers class com.eli.che1.shared.** {
    *** Companion;
}
-keepclassmembers class com.eli.sms.** {
    *** Companion;
}
-keepclassmembers class com.eli.notes.** {
    *** Companion;
}
-keep @kotlinx.serialization.Serializable class ** { *; }

# --- Retrofit + Gson (AppStore, Revenge) ---
-keep class com.eli.appstore.data.** { *; }
-keep class com.eli.revenge.data.** { *; }
-keep class com.eli.revenge.model.** { *; }
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
-dontwarn retrofit2.**
-dontwarn okhttp3.**
-dontwarn okio.**

# --- Shizuku, MapLibre, CarApp, MLKit, ZXing, Emoji2 ---
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }
-dontwarn rikka.shizuku.**
-keep class org.maplibre.** { *; }
-dontwarn org.maplibre.**
-keep class com.eli.che1.** { *; }
-keep class com.eli.che1.shared.** { *; }
-keep class com.eli.sms.** { *; }
-keep class com.eli.notes.** { *; }
-keep class androidx.car.app.** { *; }
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**
-dontwarn com.ibm.icu.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn com.google.ai.edge.**
-dontwarn javax.annotation.**
-dontwarn java.lang.invoke.**
