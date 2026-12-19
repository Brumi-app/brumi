# kotlinx.serialization brings its own R8 rules for @Serializable classes (their companions and serializers
# included); these two only make sure the generated serializers of Brumi's own classes keep their names.
# Keeping every companion object of the app was not needed and kept far more code than serialization uses.
-keepattributes *Annotation*, InnerClasses
-keep,includedescriptorclasses class app.brumi.**$$serializer { *; }
-keepclasseswithmembers class app.brumi.** { kotlinx.serialization.KSerializer serializer(...); }
