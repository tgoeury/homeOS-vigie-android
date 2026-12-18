# Les modèles sérialisés sont lus par réflexion sur leurs sérialiseurs générés.
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class io.github.tgoeury.vigie.data.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
# Retrofit lit les signatures génériques des méthodes suspendues.
-keepattributes Signature
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
