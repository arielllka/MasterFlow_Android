import java.io.File
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.util.Properties
import java.util.concurrent.TimeUnit

abstract class PrepareDevServer : DefaultTask() {
    @get:Internal abstract val projectDirectory: DirectoryProperty
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val adb: RegularFileProperty
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val serverScript: RegularFileProperty

    private fun healthy(): Boolean = runCatching {
        val connection = URI("http://127.0.0.1:18080/api/health").toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 700
            connection.readTimeout = 700
            connection.responseCode == 200 && connection.inputStream.bufferedReader().use { it.readText() }
                .replace(Regex("\\s+"), "").contains("\"service\":\"masterflow\"")
        } finally { connection.disconnect() }
    }.getOrDefault(false)

    private fun execute(command: List<String>, seconds: Long = 10): Pair<Int, String> {
        val process = ProcessBuilder(command).directory(projectDirectory.get().asFile).redirectErrorStream(true).start()
        if (!process.waitFor(seconds, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            throw GradleException("Не завершилась команда: ${command.first()}")
        }
        return process.exitValue() to process.inputStream.bufferedReader().use { it.readText() }
    }

    private fun python(): List<String> {
        val windows = System.getProperty("os.name").startsWith("Windows")
        fun executable(name: String): String? = System.getenv("PATH").orEmpty().split(File.pathSeparator)
            .map { File(it, if (windows) "$name.exe" else name) }
            .firstOrNull { it.isFile && !it.path.contains("WindowsApps", ignoreCase = true) }?.absolutePath
        val candidates = mutableListOf<List<String>>()
        if (windows) executable("py")?.let { candidates += listOf(it, "-3") }
        if (windows) {
            listOf("HKCU\\Software\\Python\\PythonCore", "HKLM\\Software\\Python\\PythonCore").forEach { key ->
                runCatching { execute(listOf("reg.exe", "query", key, "/s", "/v", "ExecutablePath"), 5) }.getOrNull()
                    ?.second?.lineSequence()?.forEach { line ->
                        Regex("^\\s*ExecutablePath\\s+REG_SZ\\s+(.+)$").find(line)?.groupValues?.get(1)?.trim()
                            ?.let { if (File(it).isFile) candidates += listOf(it) }
                    }
            }
        }
        listOf("python3", "python").forEach { name -> executable(name)?.let { candidates += listOf(it) } }
        return candidates.firstOrNull { command ->
            runCatching {
                val result = execute(command + listOf("-c", "import sys; assert sys.version_info >= (3, 8); print('masterflow-python-ok')"), 8)
                result.first == 0 && result.second.contains("masterflow-python-ok")
            }.getOrDefault(false)
        } ?: throw GradleException("Для учебного сервера нужен Python 3.8 или новее в системе, где работает Android Studio. В Windows установите Python для Windows с python.org и включите Add Python to PATH. Python только в WSL не подходит. После установки перезапустите Android Studio.")
    }

    @TaskAction fun prepare() {
        if (!healthy()) {
            val occupied = runCatching {
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", 18080), 500) }
                true
            }.getOrDefault(false)
            if (occupied) throw GradleException("Порт 18080 занят другим сервером. Освободите его и повторите запуск.")
            var command = python()
            if (System.getProperty("os.name").startsWith("Windows")) {
                val executable = File(command.first())
                val background = File(executable.parentFile, executable.nameWithoutExtension + "w.exe")
                if (background.isFile) command = listOf(background.absolutePath) + command.drop(1)
            }
            val log = File(projectDirectory.get().asFile, "server/build/server.log")
            log.parentFile.mkdirs()
            val process = ProcessBuilder(command + listOf("server/server.py", "--host", "::", "--port", "18080"))
                .directory(projectDirectory.get().asFile).redirectErrorStream(true).redirectOutput(log).start()
            var ready = false
            repeat(60) {
                if (!ready && process.isAlive) {
                    ready = healthy()
                    if (!ready) Thread.sleep(250)
                }
            }
            if (!ready) {
                if (process.isAlive) process.destroy()
                throw GradleException("Не удалось запустить учебный сервер. ${log.takeIf { it.isFile }?.readLines()?.takeLast(5)?.joinToString("\n").orEmpty()}")
            }
        }
        val tool = adb.get().asFile.absolutePath
        val devices = execute(listOf(tool, "devices"))
        if (devices.first != 0) throw GradleException("Не удалось получить устройства ADB: ${devices.second}")
        val connected = devices.second.lineSequence().map { it.trim().split(Regex("\\s+")) }
            .filter { it.size >= 2 && it[1] == "device" }.map { it[0] }.toList()
        connected.forEach { serial ->
            val result = execute(listOf(tool, "-s", serial, "reverse", "tcp:18080", "tcp:18080"))
            if (result.first != 0) throw GradleException("Не удалось подключить сервер к устройству $serial: ${result.second}")
        }
        logger.lifecycle("Master Flow API: http://127.0.0.1:18080/api/")
        if (connected.isEmpty()) logger.lifecycle("Подключите телефон по USB, разрешите отладку и повторите Run: порт будет настроен автоматически.")
    }
}

val sdkProperties = Properties().apply {
    val source = rootProject.file("local.properties")
    if (source.isFile) source.inputStream().use { load(it) }
}
val sdkPath = sdkProperties.getProperty("sdk.dir") ?: System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT")
    ?: throw GradleException("Не найден Android SDK. Откройте проект в Android Studio и выберите установленный SDK.")
val prepareDevServer = tasks.register<PrepareDevServer>("prepareDevServer") {
    projectDirectory.set(rootProject.layout.projectDirectory)
    serverScript.set(rootProject.layout.projectDirectory.file("server/server.py"))
    adb.set(File(sdkPath, "platform-tools/adb" + if (System.getProperty("os.name").startsWith("Windows")) ".exe" else ""))
    outputs.upToDateWhen { false }
}
tasks.matching { it.name == "assembleDebug" }.configureEach { finalizedBy(prepareDevServer) }
