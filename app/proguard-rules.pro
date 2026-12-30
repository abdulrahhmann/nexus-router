# Keep OkHttp / Kotlin / Room / org.json classes safe under R8
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keep class com.nexus.router.core.router.model.** { *; }
-keep class com.nexus.router.core.data.db.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
