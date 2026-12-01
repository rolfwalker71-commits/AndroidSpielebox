-keepattributes *Annotation*, InnerClasses
-keep,includedescriptorclasses class ch.rolfwalker.spielebox.**$$serializer { *; }
-keepclassmembers class ch.rolfwalker.spielebox.** { *** Companion; }
-keepclasseswithmembers class ch.rolfwalker.spielebox.** { kotlinx.serialization.KSerializer serializer(...); }

# WorkManager (über Glance) lädt seine Room-Datenbank per Reflection.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class androidx.work.impl.** { *; }
-keep class androidx.glance.** { *; }
