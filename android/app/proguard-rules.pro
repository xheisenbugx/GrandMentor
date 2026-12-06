# The Rust bridge (libgm_android.so) binds to these by JNI name: keep the class and its natives.
-keep class io.github.xheisenbugx.grandmentor.core.Native { native <methods>; }
# rustls-platform-verifier calls its Kotlin certificate verifier from Rust by JNI name.
-keep, includedescriptorclasses class org.rustls.platformverifier.** { *; }

# kotlinx.serialization: keep generated serializers of @Serializable classes.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers @kotlinx.serialization.Serializable class ** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class **$$serializer { *; }

# AndroidSVG references optional desktop classes.
-dontwarn com.caverock.androidsvg.**
