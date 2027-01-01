// Not part of any app: measures on a build machine how well a model understands Azerbaijani commands, with the assistant's own prompt and checks.
plugins { kotlin("jvm") version "2.4.21"; application }
dependencies { implementation("com.google.ai.edge.litertlm:litertlm-jvm:0.20.0") }
kotlin { jvmToolchain(21); sourceSets["main"].kotlin.srcDir("../../assistant/src/main/java/com/cahangir/asistan/core") }
application { mainClass.set("MainKt") }
