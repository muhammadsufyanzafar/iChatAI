# ============================================================
# iChatAI - Hardened R8 / ProGuard Rules
# ============================================================

# Preserve metadata required for Gson, Retrofit, and Crashlytics stack traces
-keepattributes Signature
-keepattributes InnerClasses
-keepattributes EnclosingMethod
-keepattributes Exceptions
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
-keepattributes SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile

# Strip verbose/debug/info logs in release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# ============================================================
# Project Data Models (Gson / Room / Sync Serialization Only)
# ============================================================

-keep class com.zafar.ichatai.data.BackupPackage { *; }
-keep class com.zafar.ichatai.data.SyncManifest { *; }
-keep class com.zafar.ichatai.data.FaqJson { *; }
-keep class com.zafar.ichatai.data.local.entity.** { *; }
# Server request/response types (matches their nested classes too)
-keep class com.zafar.ichatai.network.Server* { *; }

# Chat request/response DTOs (Gson reflection; streamed chunks)
-keep class com.zafar.ichatai.network.ChatCompletionRequest { *; }
-keep class com.zafar.ichatai.network.UsageOption { *; }
-keep class com.zafar.ichatai.network.ApiChatMessage { *; }
-keep class com.zafar.ichatai.network.ApiContentPart { *; }
-keep class com.zafar.ichatai.network.ApiImageUrl { *; }
-keep class com.zafar.ichatai.network.ApiFile { *; }
-keep class com.zafar.ichatai.network.ChatCompletionResponse { *; }
-keep class com.zafar.ichatai.network.ApiChoice { *; }
-keep class com.zafar.ichatai.network.ApiResponseMessage { *; }
-keep class com.zafar.ichatai.network.ApiUsage { *; }
-keep class com.zafar.ichatai.network.ApiError { *; }
-keep class com.zafar.ichatai.network.ApiErrorEnvelope { *; }

# Backup payloads and parsed summaries (Gson reflection)
-keep class com.zafar.ichatai.data.backup.BackupMessage { *; }
-keep class com.zafar.ichatai.data.backup.BackupMemory { *; }
-keep class com.zafar.ichatai.ai.SummaryLogic$Raw* { *; }

# ============================================================
# Retrofit 2 & OkHttp 3
# ============================================================

# Retrofit 2.9 doesn't ship these: without them R8 strips the types suspend functions return.
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
-dontwarn retrofit2.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**

# ============================================================
# Gson
# ============================================================

-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# ============================================================
# Google API Client & Drive
# ============================================================

-keep class com.google.api.services.drive.model.** { *; }
-keepclassmembers class * {
    @com.google.api.client.util.Key <fields>;
}
-dontwarn com.google.api.client.**
-dontwarn com.google.api.services.drive.**

# ============================================================
# Android Components
# ============================================================

-keepclassmembers class * implements android.os.Parcelable {
    public static ** CREATOR;
}
