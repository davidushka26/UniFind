plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.protobuf)
    `java-library`
}

dependencies {
    api(libs.grpc.protobuf)
    api(libs.grpc.stub)
    api(libs.grpc.kotlin.stub)
    compileOnly(libs.javax.annotation)
}

protobuf {
    protoc { artifact = libs.protoc.get().toString() }
    plugins {
        create("grpc") {
            artifact =
                libs.grpc.codegen
                    .get()
                    .toString()
        }
        create("grpckt") {
            artifact = libs.grpc.kotlin.codegen
                .get()
                .toString() + ":jdk8@jar"
        }
    }
    generateProtoTasks {
        all().configureEach {
            plugins {
                create("grpc")
                create("grpckt")
            }
        }
    }
}
