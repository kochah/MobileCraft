# Keep JNI classes invoked from native Rust code
-keep class com.mobilecraft.pdfcraft.engine.NativePdfEngine { *; }
-keep class com.mobilecraft.kit.bridge.EngineException { *; }

# Keep kotlinx.serialization DTOs and generated serializers
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-keep class com.mobilecraft.pdfcraft.engine.** { *; }
-keep class com.mobilecraft.kit.storage.RecentDocEntry { *; }
-keep class com.mobilecraft.kit.storage.RecentDocEntry$** { *; }
-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}
-keep,includedescriptorclasses class com.mobilecraft.**$$serializer { *; }
-keepclassmembers class com.mobilecraft.** {
    *** Companion;
}
