pluginManagement {
    repositories {
        // 官方源优先（CI 在海外；国内镜像偶发 502 时不会拖垮整次构建），镜像作为后备
        google()
        mavenCentral()
        gradlePluginPortal()
        maven("https://maven.aliyun.com/repository/gradle-plugin")
        maven("https://maven.aliyun.com/repository/public")
        maven("https://maven.aliyun.com/repository/google")
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://maven.aliyun.com/repository/google")
        maven("https://maven.aliyun.com/repository/public")
        maven("https://mirrors.tencent.com/nexus/repository/maven-public/")
    }
}

rootProject.name = "WenmoArena"
include(":app")
