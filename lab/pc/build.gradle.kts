// Plays the phone against the Windows program, with the phone's own core/Wire.kt.
plugins { kotlin("jvm") version "2.4.21"; application }
kotlin { jvmToolchain(21); sourceSets["main"].kotlin.srcDir("../../assistant/src/main/java/com/cahangir/asistan/core") }
application { mainClass.set("MainKt") }
