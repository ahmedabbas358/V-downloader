@file:Suppress("UnstableApiUsage")

import com.android.build.api.variant.FilterConfiguration
import java.io.FileInputStream
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.room)
    alias(libs.plugins.ktfmt.gradle)
}

val keystorePropertiesFile: File = rootProject.file("keystore.properties")

val isBundleRequested = gradle.startParameter.taskNames.any {
    it.contains("bundle", ignoreCase = true)
}

val splitApks = !isBundleRequested

val abiCodes = mapOf(
    "armeabi-v7a" to 1,
    "arm64-v8a" to 2,
    "x86" to 3,
    "x86_64" to 4
)

val baseVersionName = currentVersion.name
val currentVersionCode = currentVersion.code.toInt()

android {

    namespace = "com.junkfood.seal"

    compileSdk = 35

    if (keystorePropertiesFile.exists()) {

        val keystoreProperties = Properties()

        keystoreProperties.load(
            FileInputStream(keystorePropertiesFile)
        )

        signingConfigs {
            create("githubPublish") {

                keyAlias =
                    keystoreProperties["keyAlias"].toString()

                keyPassword =
                    keystoreProperties["keyPassword"].toString()

                storeFile =
                    file(keystoreProperties["storeFile"]!!)

                storePassword =
                    keystoreProperties["storePassword"].toString()
            }
        }
    }


    buildFeatures {
        buildConfig = true
    }


    defaultConfig {

        applicationId = "com.vdownloader.app"

        minSdk = 24

        targetSdk = 35

        versionCode = currentVersionCode

        versionName = baseVersionName

        testInstrumentationRunner =
            "androidx.test.runner.AndroidJUnitRunner"

        vectorDrawables {
            useSupportLibrary = true
        }

        buildConfigField("String", "BILLING_CHANNEL", "\"DIRECT\"")
        buildConfigField("boolean", "PRO_ENFORCEMENT_ENABLED", "false")
        buildConfigField(
            "String",
            "ENTITLEMENT_VERIFY_ENDPOINT",
            "\"https://v-downloader-admin.vercel.app/api/v1/client/verify\""
        )
        buildConfigField(
            "String",
            "LICENSE_PUBLIC_KEY_SPKI_B64",
            "\"MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEKtCiflagFiEdfI6XjO/88Yr+nXUs7l59NKcZ5fI2hRRrFWr5x70T9W6anlHSo+qD72I+Dlc48dtQ68aXrHF1rQ==\""
        )
    }


    splits {

        abi {

            isEnable = splitApks

            reset()

            include(
                "armeabi-v7a",
                "arm64-v8a",
                "x86",
                "x86_64"
            )

            isUniversalApk = true
        }
    }


    androidComponents {

        onVariants { variant ->

            variant.outputs.forEach { output ->

                val abi =
                    output.filters
                        .find {
                            it.filterType ==
                                FilterConfiguration.FilterType.ABI
                        }
                        ?.identifier


                output.versionCode.set(
                    currentVersionCode +
                        (abiCodes[abi] ?: 0)
                )
            }
        }
    }


    room {
        schemaDirectory(
            "$projectDir/schemas"
        )
    }


    ksp {
        arg(
            "room.incremental",
            "true"
        )
    }


    buildTypes {

        release {

            isMinifyEnabled = true

            isShrinkResources = true

            proguardFiles(
                getDefaultProguardFile(
                    "proguard-android-optimize.txt"
                ),
                "proguard-rules.pro"
            )


            resValue(
                "string",
                "app_name",
                "V-Media Pro"
            )

            if (keystorePropertiesFile.exists()) {

                signingConfig =
                    signingConfigs.getByName(
                        "githubPublish"
                    )

            } else {

                signingConfig =
                    signingConfigs.getByName(
                        "debug"
                    )
            }
        }


        debug {

            if (keystorePropertiesFile.exists()) {

                signingConfig =
                    signingConfigs.getByName(
                        "githubPublish"
                    )
            }


            resValue(
                "string",
                "app_name",
                "V-Media Pro"
            )
        }
    }


    flavorDimensions += "publishChannel"


    productFlavors {

        create("generic") {

            dimension =
                "publishChannel"

            isDefault = true
        }


        create("githubPreview") {

            dimension =
                "publishChannel"

            resValue(
                "string",
                "app_name",
                "V-Media Pro"
            )
        }


        create("fdroid") {

            dimension =
                "publishChannel"

            versionName =
                "$baseVersionName-(F-Droid)"

            buildConfigField("String", "BILLING_CHANNEL", "\"FOSS\"")
            buildConfigField("String", "ENTITLEMENT_VERIFY_ENDPOINT", "\"\"")
        }


        create("play") {

            dimension =
                "publishChannel"

            buildConfigField("String", "BILLING_CHANNEL", "\"PLAY\"")
        }
    }


    lint {

        disable.addAll(
            listOf(
                "MissingTranslation",
                "ExtraTranslation",
                "MissingQuantity"
            )
        )
    }


    kotlinOptions {

        freeCompilerArgs =
            freeCompilerArgs +
                "-opt-in=kotlin.RequiresOptIn"
    }


    packaging {

        resources {

            excludes +=
                "/META-INF/{AL2.0,LGPL2.1}"
        }


        jniLibs {

            useLegacyPackaging = true
        }
    }


    androidResources {

        generateLocaleConfig = true
    }
}


ktfmt {

    kotlinLangStyle()
}


kotlin {

    jvmToolchain(21)
}


dependencies {

    implementation(project(":color"))

    implementation(libs.bundles.core)

    implementation(
        libs.androidx.lifecycle.runtimeCompose
    )


    implementation(
        platform(
            libs.androidx.compose.bom
        )
    )

    implementation(
        libs.bundles.androidxCompose
    )

    implementation(
        libs.bundles.accompanist
    )


    implementation(
        libs.coil.kt.compose
    )


    implementation(
        libs.kotlinx.serialization.json
    )


    implementation(
        libs.koin.android
    )


    implementation(
        libs.koin.compose
    )


    implementation(
        libs.room.runtime
    )

    implementation(
        libs.room.ktx
    )

    ksp(
        libs.room.compiler
    )


    implementation(
        libs.okhttp
    )


    implementation(
        libs.bundles.youtubedlAndroid
    )


    implementation(
        libs.mmkv
    )


    implementation(
        libs.androidx.work.runtime.ktx
    )


    implementation(
        libs.androidx.media3.exoplayer
    )


    implementation(
        libs.androidx.media3.ui
    )


    testImplementation(
        libs.junit4
    )


    androidTestImplementation(
        libs.androidx.test.ext
    )


    androidTestImplementation(
        libs.androidx.test.espresso.core
    )


    debugImplementation(
        libs.androidx.compose.ui.tooling
    )


    implementation(
        "androidx.core:core-splashscreen:1.0.1"
    )

    "playImplementation"(
        libs.play.billing.ktx
    )
}