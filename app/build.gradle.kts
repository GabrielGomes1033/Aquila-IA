import java.util.Properties

plugins {
    id("com.android.application")
}

// a chave que assina fica fora do projeto, do Git e do OneDrive
val keyFile = providers.environmentVariable("AQUILA_CHAVES").orNull?.let { file("$it/chave.properties") }?.takeIf { it.exists() }

val store = Properties().apply { rootProject.file("loja.properties").inputStream().use(::load) }
fun store(name: String) = store.getProperty(name, "").trim()

android {
    namespace = "ai.aquila.celular"
    compileSdk = 36
    // compila o espeak-ng, em src/main/cpp
    ndkVersion = "28.2.13676358"
    externalNativeBuild { ndkBuild { path = file("src/main/cpp/Android.mk") } }
    defaultConfig {
        applicationId = "ai.aquila.celular"
        minSdk = 26
        targetSdk = 36
        versionCode = 37
        versionName = "0.19.0"
        buildConfigField("String", "MICROSOFT", "\"${store("microsoft.cliente")}\"")
        ndk { abiFilters += "arm64-v8a" }
    }
    signingConfigs {
        if (keyFile != null) create("release") {
            val values = Properties().apply { keyFile.inputStream().use(::load) }
            storeFile = keyFile.resolveSibling(values.getProperty("arquivo"))
            storePassword = values.getProperty("senha")
            keyAlias = values.getProperty("nome")
            keyPassword = values.getProperty("senha")
        }
    }
    buildFeatures { buildConfig = true }
    // a voz é lida direto do aplicativo instalado
    androidResources { noCompress += "onnx" }
    flavorDimensions += "edicao"
    productFlavors {
        // para uso próprio: chaves da Groq e da Tavily coladas pela pessoa
        create("pessoal") {
            dimension = "edicao"
            buildConfigField("boolean", "LOJA", "false")
            for (name in listOf("CONTATO", "POLITICA", "CODIGO", "DENUNCIA", "DENUNCIA_CAMPOS")) buildConfigField("String", name, "\"\"")
        }
        // Play Store: sem serviços de IA de terceiros, com denúncia, política e licenças
        create("loja") {
            dimension = "edicao"
            applicationId = "ai.aquila.assistente"
            buildConfigField("boolean", "LOJA", "true")
            buildConfigField("String", "CONTATO", "\"${store("contato")}\"")
            buildConfigField("String", "POLITICA", "\"${store("politica")}\"")
            buildConfigField("String", "CODIGO", "\"${store("codigo")}\"")
            buildConfigField("String", "DENUNCIA", "\"${store("denuncia.formulario")}\"")
            buildConfigField("String", "DENUNCIA_CAMPOS", "\"${listOf("motivo", "pergunta", "resposta").joinToString("|") { store("denuncia.campo.$it") }}\"")
        }
    }
    buildTypes {
        release { signingConfig = signingConfigs.findByName("release") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { it.maxParallelForks = 3 }
        }
    }
    // o idioma é escolhido dentro do aplicativo: a loja precisa entregar os dois
    bundle { language { enableSplit = false } }
    lint { abortOnError = true }
}

// a loja exige contato, política, código e denúncia funcionando. -PensaioLoja compila só para testar
run {
    // sem o cadastro na Microsoft, o botão do Outlook só não aparece
    val missing = store.stringPropertyNames().filter { it != "microsoft.cliente" && store(it).isEmpty() }.sorted()
    val rehearsal = providers.gradleProperty("ensaioLoja").isPresent
    tasks.matching { it.name == "preLojaReleaseBuild" }.configureEach {
        doFirst { if (missing.isNotEmpty() && !rehearsal) throw GradleException("Preencha em loja.properties: ${missing.joinToString()}") }
    }
}

dependencies {
    // lê os pacotes do Kiwix (GPL-3.0)
    implementation("org.kiwix:libkiwix:2.7.0")
    // roda o modelo no celular (Apache-2.0)
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.21.0")
    // roda a voz da AQUILA no celular (MIT)
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.32.0")
    constraints {
        // a versão que vem com o litertlm tem a falha GHSA-xxph-c9ww-hj94
        implementation("com.google.guava:guava:33.7.2-android")
    }
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
}
