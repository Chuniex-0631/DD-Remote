// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

// The Android controller: the shared core (controller/core/mobile, as an AAR) and pages in a WebView. It shares
// the host's Gradle wrapper and version catalog; scripts/build-android-controller.sh builds it.
pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
    versionCatalogs { create("libs") { from(files("../../host/android/gradle/libs.versions.toml")) } }
}
rootProject.name = "DDRemoteController"
include(":app")
