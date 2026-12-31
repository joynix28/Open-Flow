# R8 activé : le gros du poids (icônes Material inutilisées, code mort
# des bibliothèques) part. On garde les noms des classes de l'app et des
# modèles sérialisés pour ne rien casser en réflexion/sérialisation.
-keepattributes *Annotation*
-keep class com.botillon.flowscribe.** { *; }
-keep class kotlinx.serialization.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
# Tink (via security-crypto) référence des classes optionnelles absentes
# de l'APK : R8 doit les ignorer, elles ne sont jamais appelées.
-dontwarn com.google.api.client.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn org.joda.time.**
-dontwarn com.google.crypto.tink.**
# Liaison système : classes chargées par nom dans un autre processus ou par JNI.
-keep class io.github.joynix28.hearing.** { *; }
-keep class io.github.muntashirakon.** { *; }
-keep class org.conscrypt.** { *; }
-keep class org.bouncycastle.jcajce.provider.** { *; }
-keep class org.bouncycastle.jce.provider.** { *; }
-keep class rikka.shizuku.** { *; }
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn android.sun.**
-dontwarn sun.security.**
-dontwarn javax.naming.**
-keep class dev.lyo.callrec.userservice.RootMain { *; }
-keep class org.lsposed.hiddenapibypass.** { *; }
