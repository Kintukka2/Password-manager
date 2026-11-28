# Conservative: shrink libraries, never rename or strip the app itself.
-dontobfuscate
-keep class app.voidvault.** { *; }
-keepattributes Signature, *Annotation*, InnerClasses, EnclosingMethod
# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class app.voidvault.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class app.voidvault.**$$serializer { *; }
-keepclassmembers class app.voidvault.** { *** Companion; }
# BouncyCastle Argon2 (only the generator is used)
-keep class org.bouncycastle.crypto.generators.Argon2BytesGenerator { *; }
-keep class org.bouncycastle.crypto.params.Argon2Parameters** { *; }
-dontwarn org.bouncycastle.**
-dontwarn javax.naming.**
