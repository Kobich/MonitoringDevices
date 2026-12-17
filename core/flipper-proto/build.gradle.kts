plugins {
    `java-library`
    id("com.google.protobuf") version "0.9.5"
}

java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}

val schemas = rootProject.file("vendor/FlipperZeroKit/flipper/src/main/proto")
check(schemas.isDirectory) { "Run git submodule update --init vendor/FlipperZeroKit" }
sourceSets.main {
    proto.srcDir(schemas)
}

val protobufVersion = "4.32.1"
dependencies {
    api("com.google.protobuf:protobuf-javalite:$protobufVersion")
}

protobuf {
    protoc { artifact = "com.google.protobuf:protoc:$protobufVersion" }
    generateProtoTasks {
        all().configureEach {
            builtins {
                named("java") { option("lite") }
            }
        }
    }
}
