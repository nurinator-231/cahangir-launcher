-dontobfuscate
# LiteRT-LM's native code finds these by name.
-keep class com.google.ai.edge.litertlm.** { *; }
# Room makes this one by reflection, if the library ever asks for it.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
