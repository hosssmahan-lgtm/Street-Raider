plugins {
    id("com.android.application")
}

android {
    namespace = "com.webapp.bigfight.dmbw"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.webapp.bigfight.dmbw"
        minSdk = 21
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"

        val marketApplicationId = "ir.mservices.market"
        val marketBindAddress = "ir.mservices.market.InAppBillingService.BIND"
        manifestPlaceholders["marketApplicationId"] = marketApplicationId
        manifestPlaceholders["marketBindAddress"] = marketBindAddress
        manifestPlaceholders["marketPermission"] = "$marketApplicationId.BILLING"

        buildConfigField(
            "String",
            "IAB_PUBLIC_KEY",
            "\"MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQCKcfUmI/qtc9C0K7K1c5Vvwd1sN6vARqB2k24GHBNhVW00kCnDDmhthUNGRvPd9yyFIYG/nK6kB00GcVusMK8rBb2WWEMwI76PlT9+b1EhZ17zQ1VdElBT4r5QEoB7bfqXLlfwe/CwK8WLCYXfLZ4cUDfOPNWmf8VDZTTUeqxKHwIDAQAB\""
        )
    }

    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // The game HTML is copied into assets as index.html at build time.
    sourceSets {
        getByName("main") {
            assets.srcDir(layout.buildDirectory.dir("generated/gameAssets"))
        }
    }
}

val copyGameHtml by tasks.registering(Copy::class) {
    from(rootProject.layout.projectDirectory.file("Street_Raiders_Myket_Fixed.html"))
    rename("Street_Raiders_Myket_Fixed.html", "index.html")
    into(layout.buildDirectory.dir("generated/gameAssets"))
}

tasks.named("preBuild") {
    dependsOn(copyGameHtml)
}

dependencies {
    implementation("ir.myket:billing:2.3")
}
