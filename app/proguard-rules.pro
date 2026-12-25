# PinFlow ProGuard / R8 rules
# Keep annotations and generic signatures needed by kotlinx.serialization
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# Keep all @Serializable domain models and generated serializers
-keep class com.alejobarrios.pinflow.domain.model.** { *; }
-keepclassmembers class com.alejobarrios.pinflow.domain.model.** {
    public static final ** Companion;
    public static ** serializer();
}
