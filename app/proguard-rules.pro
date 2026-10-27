# Reglas de R8 para el APK de release.
#
# Este fichero lo referencia app/build.gradle.kts. Si no existe, R8 avisa pero
# el build continúa, y el aviso fácil de pasar por alto es que la primera clase
# que necesite una regla desaparezca del APK de release y solo se detecte en el
# bar. Las bibliotecas aportan sus propias reglas de consumidor (Room, Hilt,
# Compose); aquí solo van las del proyecto.
#
# Ver docs/auditoria.md, hallazgo M2.

# --- kotlinx.serialization ---------------------------------------------------
#
# El serializador se localiza por reflexión sobre el companion. Sin estas reglas,
# las clases @Serializable desaparecen al ofuscar el release, y el fallo solo
# aparece en el dispositivo, nunca en las pruebas de la JVM.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}

-if @kotlinx.serialization.Serializable class ** {
    static **$* *;
}
-keepclassmembers class <2>$<3> {
    kotlinx.serialization.KSerializer serializer(...);
}

# Si las clases se anotan con @Serializable y se serializan por nombre, hay que
# conservar los nombres de campo. Sin esto, una clave de un JSON guardado cambia
# de nombre al publicar y la outbox antigua deja de poder leerse.
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault

# --- SQLCipher ------------------------------------------------------------------
#
# La biblioteca nativa llama por JNI a clases de net.zetetic.database. R8 no ve
# esas llamadas y, sin estas reglas, las quita del release: la base no abre y el
# fallo solo aparece en la tablet. Son las reglas que indica el README de
# sqlcipher-android.
-keep,includedescriptorclasses class net.zetetic.database.** { *; }
-keep,includedescriptorclasses interface net.zetetic.database.** { *; }

# Fase 3: servidor Ktor (Netty) y certificado con BouncyCastle.
-keep class io.netty.** { *; }
-dontwarn io.netty.**
-dontwarn org.slf4j.**
-dontwarn reactor.blockhound.**
-dontwarn org.eclipse.jetty.**
-dontwarn com.aayushatharva.brotli4j.**
-dontwarn com.github.luben.zstd.**
-dontwarn com.jcraft.jzlib.**
-dontwarn lzma.sdk.**
-dontwarn net.jpountz.**
-dontwarn org.apache.log4j.**
-dontwarn org.apache.logging.log4j.**
-dontwarn org.jboss.marshalling.**
-dontwarn com.google.protobuf.**
-dontwarn com.ning.compress.**
-dontwarn com.oracle.svm.core.annotate.**
-dontwarn org.conscrypt.**
-dontwarn javax.naming.**
-keep class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**
-dontwarn java.lang.management.ManagementFactory
-dontwarn java.lang.management.RuntimeMXBean
