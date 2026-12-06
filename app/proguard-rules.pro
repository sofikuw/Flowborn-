# ProGuard / R8 keep rules for Flowborn

-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable

# kotlinx.serialization
-keepclassmembers class kotlinx.serialization.json.** { *; }
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-dontwarn kotlinx.serialization.**

-keep,includedescriptorclasses class com.example.domain.model.** { *; }
-keep,includedescriptorclasses class com.example.data.remote.**$$serializer { *; }
-keepclassmembers class com.example.data.remote.** {
    *** Companion;
}
-keep,includedescriptorclasses class com.example.ui.navigation.** { *; }

# Room entities & DAOs
-keep class com.example.data.local.** { *; }

# Navigation Compose & Lifecycle
-keepnames class * extends androidx.lifecycle.ViewModel

# OkHttp / Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**

# Firebase / Google Identity / Credential Manager
-keepattributes Exceptions
-dontwarn com.google.firebase.**
-dontwarn com.google.android.gms.**
-dontwarn androidx.credentials.**
