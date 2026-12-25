# ML Kit GenAI Prompt API / AICore
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**
-keep class com.google.android.gms.** { *; }

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class io.github.deedtm.omniterm.**$$serializer { *; }
-keepclassmembers class io.github.deedtm.omniterm.** {
    *** Companion;
}
-keepclasseswithmembers class io.github.deedtm.omniterm.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Ktor / OkHttp
-dontwarn io.ktor.**
-dontwarn okhttp3.**
-dontwarn okio.**

# PDFBox-Android
-keep class com.tom_roush.pdfbox.** { *; }
-dontwarn com.tom_roush.pdfbox.**
-dontwarn org.bouncycastle.**

# Jetpack Glance Widgets
-keep class androidx.glance.** { *; }
-dontwarn androidx.glance.**
-keep class io.github.deedtm.omniterm.widget.** { *; }
