// Desktop-реализация подмножества Android API, которым пользуется общий код из :shared.
//
// Общий код (jvmSharedMain) на Android компилируется против настоящего android.jar, а на Desktop —
// против этого модуля: те же имена классов и методов (android.content.Context, android.net.Uri,
// android.widget.Toast, android.os.SystemClock, androidx.lifecycle.*, coil.* ...), но с настольным
// поведением: SharedPreferences в том же XML-формате, тосты-оверлеи, буфер обмена, диалоги выбора файлов.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}

dependencies {
    api(libs.compose.runtime)
    api(libs.compose.ui)
    api(libs.compose.foundation)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.compose.ui.backhandler)

    // lifecycle для Desktop из тех же пакетов androidx.lifecycle.*, что и на Android
    api("org.jetbrains.androidx.lifecycle:lifecycle-runtime:2.9.6")
    api("org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose:2.9.6")
    api("org.jetbrains.androidx.lifecycle:lifecycle-viewmodel:2.9.6")
    api("org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose:2.9.6")

    testImplementation(kotlin("test"))
    // нативная Skia для тестов: графика//coil-загрузчик раскладывают PNG через org.jetbrains.skia
    testImplementation(compose.desktop.currentOs)
}

// ---- Ресурсы общего кода для Desktop ----
//
// На Android ресурсы (drawable/raw/mipmap) лежат в shared/src/androidMain/res и компилируются AAPT.
// Для Desktop та же задача делает то же самое руками: кладёт файлы в classpath (res/<dir>/<file>),
// генерирует R-класс с теми же именами (com.myplayer.app.shared.R) и таблицу «id → файл».
val sharedResDir = rootProject.layout.projectDirectory.dir("shared/src/androidMain/res")
val generatedDesktopRDir = layout.buildDirectory.dir("generated/sources/desktopR")
val generatedDesktopResDir = layout.buildDirectory.dir("generated/resources/desktopRes")

val generateDesktopR = tasks.register("generateDesktopR") {
    val resRoot: File = sharedResDir.asFile
    val sourcesDir: File = generatedDesktopRDir.get().asFile
    val resourcesDir: File = generatedDesktopResDir.get().asFile
    inputs.dir(resRoot)
    outputs.dirs(sourcesDir, resourcesDir)
    doLast {
        val root = resRoot
        val outSrc = sourcesDir
        val outRes = resourcesDir
        outSrc.deleteRecursively()
        outRes.deleteRecursively()

        val resourceTypes = listOf("drawable", "raw", "mipmap")
        // как на Android 26+: адаптивный значок (anydpi) важнее готового растра, затем nodpi и плотности
        fun qualifierRank(type: String, dirName: String): Int = when {
            dirName.contains("-anydpi") -> -1
            dirName == type -> 60
            dirName.endsWith("-nodpi") -> 0
            dirName.endsWith("-xxxhdpi") -> 10
            dirName.endsWith("-xxhdpi") -> 20
            dirName.endsWith("-xhdpi") -> 30
            dirName.endsWith("-hdpi") -> 40
            dirName.endsWith("-mdpi") -> 50
            else -> 70
        }

        class Entry(val id: Int, val type: String, val name: String, val dir: String, val file: String)

        val entries = ArrayList<Entry>()
        var nextId = 1
        val dirs = root.listFiles { f -> f.isDirectory }.orEmpty()
        for (type in resourceTypes) {
            val qualifierDirs = dirs.filter { it.name == type || it.name.startsWith("$type-") }
                .sortedBy { qualifierRank(type, it.name) }
            val names = sortedSetOf<String>()
            for (dir in qualifierDirs) {
                dir.listFiles { f -> f.isFile }?.forEach { names.add(it.nameWithoutExtension) }
            }
            for (name in names) {
                // keep.xml — директива сжатия ресурсов AAPT (tools:keep), drawable из неё не создаётся
                if (name == "keep") continue
                val file = qualifierDirs.firstNotNullOfOrNull { dir ->
                    dir.listFiles { f -> f.isFile && f.nameWithoutExtension == name }?.firstOrNull()
                } ?: continue
                entries.add(Entry(nextId++, type, name, file.parentFile.name, file.name))
            }
        }

        // Цвета из values/*.xml: они нужны адаптивным значкам (mipmap-anydpi-v26/*.xml ссылается
        // на фон вида @color/ic_launcher_background), а на Desktop таблицы ресурсов AAPT нет.
        val colorPattern = Regex("<color\\s+name=\"([^\"]+)\"\\s*>([^<]+)</color>")
        val colors = LinkedHashMap<String, Long>()
        root.listFiles { f -> f.isDirectory && f.name == "values" }.orEmpty()
            .flatMap { dir -> dir.listFiles { f -> f.isFile && f.extension == "xml" }.orEmpty().toList() }
            .forEach { file ->
                colorPattern.findAll(file.readText()).forEach { match ->
                    val value = match.groupValues[2].trim()
                    // форматы Android: #RGB, #ARGB, #RRGGBB, #AARRGGBB
                    val digits = if (value.startsWith("#")) value.substring(1) else ""
                    val argb = when (digits.length) {
                        3 -> 0xFF000000L or digits.map { it.toString().repeat(2).toLong(16) }.reduce { acc, part -> (acc shl 8) or part }
                        4 -> digits.map { it.toString().repeat(2).toLong(16) }.reduce { acc, part -> (acc shl 8) or part }
                        6 -> 0xFF000000L or digits.toLong(16)
                        8 -> digits.toLong(16)
                        else -> null
                    }
                    argb?.let { colors[match.groupValues[1]] = it }
                }
            }

        for (entry in entries) {
            val target = outRes.resolve("res/${entry.dir}/${entry.file}")
            target.parentFile.mkdirs()
            root.resolve("${entry.dir}/${entry.file}").copyTo(target, overwrite = true)
        }

        val packageDir = outSrc.resolve("com/myplayer/app/shared")
        packageDir.mkdirs()
        packageDir.resolve("R.kt").writeText(buildString {
            appendLine("package com.myplayer.app.shared")
            appendLine()
            appendLine("// Сгенерировано задачей generateDesktopR из shared/src/androidMain/res — не редактировать.")
            appendLine("object R {")
            for (type in resourceTypes) {
                appendLine("    object $type {")
                entries.filter { it.type == type }.forEach { appendLine("        const val ${it.name} = ${it.id}") }
                appendLine("    }")
            }
            appendLine("}")
        })
        packageDir.resolve("DesktopResourceTable.kt").writeText(buildString {
            appendLine("package com.myplayer.app.shared")
            appendLine()
            appendLine("// Сгенерировано задачей generateDesktopR — не редактировать.")
            appendLine("class DesktopResourceEntry(val id: Int, val type: String, val name: String, val path: String)")
            appendLine()
            appendLine("object DesktopResourceTable {")
            appendLine("    val entries: List<DesktopResourceEntry> = listOf(")
            entries.forEach { appendLine("        DesktopResourceEntry(${it.id}, \"${it.type}\", \"${it.name}\", \"res/${it.dir}/${it.file}\"),") }
            appendLine("    )")
            appendLine()
            appendLine("    /** Цвета из каталога values (ARGB). */")
            appendLine("    val colors: Map<String, Int> = mapOf(")
            colors.forEach { (name, argb) -> appendLine("        \"$name\" to ${argb.toInt()},") }
            appendLine("    )")
            appendLine("}")
        })
        logger.lifecycle("generateDesktopR: ${entries.size} resources for desktop")
    }
}

kotlin {
    sourceSets {
        main {
            kotlin.srcDir(generatedDesktopRDir)
            resources.srcDir(generatedDesktopResDir)
        }
    }
}

tasks.named("compileKotlin") { dependsOn(generateDesktopR) }
tasks.withType<ProcessResources>().configureEach { dependsOn(generateDesktopR) }

tasks.withType<Test>().configureEach {
    // без предела тестовая машина берёт четверть ОЗУ машины; проверкам слоя совместимости хватает 1 ГБ
    maxHeapSize = "1g"
}
