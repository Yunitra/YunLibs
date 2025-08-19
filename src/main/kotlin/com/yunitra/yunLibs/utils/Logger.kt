@file:Suppress("unused")
package com.yunitra.yunLibs.utils

import org.bukkit.Bukkit
import org.bukkit.plugin.java.JavaPlugin
import java.util.logging.Level
import java.util.concurrent.ConcurrentHashMap
import java.util.logging.Logger as JULLogger

/**
 * Logger utility based on Bukkit/Paper's native plugin logger.
 * 日志工具，基于 Bukkit/Paper 的原生插件日志器。
 *
 * - Automatically infers plugin context from the call site (stack trace).
 *   根据调用栈自动推断插件上下文。
 * - Per-plugin and per-package (module) debug levels with thresholds:
 *   按插件与按包（模块）支持调试级别，阈值如下：
 *   info/warn/error/fatal: >= 0
 *   fine:   >= 1
 *   finer:  >= 2
 *   finest: >= 3
 */
object Logger {
    /**
     * Default debug level when no plugin/package-specific level is set.
     * 当未设置插件或包（模块）级别时使用的默认调试级别。
     */
    @Volatile
    var defaultDebugLevel: Int = 0

    /**
     * Enable color processing using ColorProcessor.
     * 是否启用使用 `ColorProcessor` 的彩色文本处理。
     */
    @Volatile
    var enableColorProcessing: Boolean = true

    /**
     * Convert section codes to ANSI for console output.
     * 将 § 颜色码转换为 ANSI 以用于控制台输出。
     */
    @Volatile
    var enableAnsiForConsole: Boolean = true

    // Cache ANSI support detection
    @Volatile
    private var ansiSupportedCache: Boolean? = null

    /**
     * Per-plugin debug levels (keyed by plugin name).
     * 按插件维度的调试级别（使用插件名作为键）。
     */
    private val pluginLevels = ConcurrentHashMap<String, Int>()

    /**
     * Per-package (module) debug levels, resolved by longest-prefix match.
     * 按包（模块）维度的调试级别，使用“最长前缀匹配”进行解析。
     */
    private val packageLevels = ConcurrentHashMap<String, Int>()

    private data class CallContext(
        val logger: JULLogger,
        val plugin: JavaPlugin?,
        val packageName: String
    )

    private fun resolveContext(): CallContext {
        val stack = Throwable().stackTrace
        var firstPackage = ""
        for (element in stack) {
            val className = element.className
            if (className == Logger::class.java.name) continue
            try {
                val clazz = Class.forName(className)
                val pkg = clazz.packageName ?: ""
                if (firstPackage.isEmpty()) firstPackage = pkg
                try {
                    val plugin = JavaPlugin.getProvidingPlugin(clazz)
                    return CallContext(plugin.logger, plugin, pkg)
                } catch (_: IllegalArgumentException) {
                    // class not provided by a plugin, continue
                }
            } catch (_: ClassNotFoundException) {
                // class unavailable
            } catch (_: LinkageError) {
                // ignore linkage issues and continue
            }
        }
        return CallContext(Bukkit.getLogger(), null, firstPackage)
    }

    private fun levelFor(ctx: CallContext): Int {
        // Module(package) level takes precedence (longest prefix wins)
        if (ctx.packageName.isNotEmpty()) {
            var bestLen = -1
            var bestLevel: Int? = null
            for ((prefix, lvl) in packageLevels) {
                if (ctx.packageName.startsWith(prefix) && prefix.length > bestLen) {
                    bestLen = prefix.length
                    bestLevel = lvl
                }
            }
            if (bestLevel != null) return bestLevel
        }
        // Plugin-level next
        ctx.plugin?.let { plugin ->
            pluginLevels[plugin.name]?.let { return it }
        }
        // Fallback
        return defaultDebugLevel
    }

    private inline fun logIf(
        minDebug: Int,
        level: Level,
        message: String,
        throwable: Throwable? = null,
        crossinline decorate: (String) -> String = { it }
    ) {
        val ctx = resolveContext()
        if (levelFor(ctx) < minDebug) return
        val decorated = decorate(message)
        val processed = if (enableColorProcessing) ColorProcessor.process(decorated) else decorated
        val msg = if (enableAnsiForConsole) {
            if (isAnsiSupported()) ColorProcessor.toAnsi(processed) else ColorProcessor.strip(processed)
        } else {
            ColorProcessor.strip(processed) // explicitly avoid leaking § codes in plain console
        }
        if (throwable != null) {
            ctx.logger.log(level, msg, throwable)
        } else {
            ctx.logger.log(level, msg)
        }
    }

    private fun isAnsiSupported(): Boolean {
        ansiSupportedCache?.let { return it }
        // Heuristics based on common env vars and platforms
        val env = System.getenv()
        val os = System.getProperty("os.name").lowercase()
        var supported = false
        // Common indicators
        val term = env["TERM"]?.lowercase()
        val colorTerm = env["COLORTERM"]?.lowercase()
        if (!term.isNullOrEmpty()) {
            if (term.contains("xterm") || term.contains("ansi") || term.contains("vt100") || term.contains("screen") || term.contains("linux") || term.contains("cygwin")) {
                supported = true
            }
        }
        if (!colorTerm.isNullOrEmpty()) {
            if (colorTerm.contains("truecolor") || colorTerm.contains("24bit") || colorTerm.contains("ansi")) supported = true
        }
        // Windows terminals
        if (os.contains("windows")) {
            // Windows Terminal / VS Code / ConEmu / ANSICON
            if (env.containsKey("WT_SESSION") || env.containsKey("TERM_PROGRAM") || env.containsKey("VSCODE_PID") ||
                env.containsKey("ConEmuANSI") || env.containsKey("ANSICON") || env.containsKey("CI")) {
                supported = true
            }
        }
        // If Java console is null (e.g., redirected), avoid ANSI
        if (System.console() == null) {
            // don't override true positives from env, but if still false keep false
        }
        ansiSupportedCache = supported
        return supported
    }

    /**
     * Log an info-level message.
     * 记录一条信息级别的日志。
     */
    fun info(message: String, throwable: Throwable? = null) =
        logIf(0, Level.INFO, message, throwable)

    /**
     * Log a warning-level message.
     * 记录一条警告级别的日志。
     */
    fun warn(message: String, throwable: Throwable? = null) =
        logIf(0, Level.WARNING, message, throwable)

    /**
     * Log an error-level message.
     * 记录一条错误级别的日志。
     */
    fun error(message: String, throwable: Throwable? = null) =
        logIf(0, Level.SEVERE, message, throwable)

    /**
     * Log a fatal-level message (prefixed with [FATAL]).
     * 记录一条致命级别的日志（带有 [FATAL] 前缀）。
     */
    fun fatal(message: String, throwable: Throwable? = null) =
        logIf(0, Level.SEVERE, "[FATAL] $message", throwable)

    /**
     * Log a debug message at level 1 (fine). Requires debug level >= 1.
     * 记录一条 1 级调试日志（fine），需要调试级别 >= 1。
     */
    fun fine(message: String, throwable: Throwable? = null) =
        logIf(1, Level.INFO, message, throwable) { "[DEBUG] $it" }

    /**
     * Log a debug message at level 2 (finer). Requires debug level >= 2.
     * 记录一条 2 级调试日志（finer），需要调试级别 >= 2。
     */
    fun finer(message: String, throwable: Throwable? = null) =
        logIf(2, Level.INFO, message, throwable) { "[DEBUG] $it" }

    /**
     * Log a debug message at level 3 (finest). Requires debug level >= 3.
     * 记录一条 3 级调试日志（finest），需要调试级别 >= 3。
     */
    fun finest(message: String, throwable: Throwable? = null) =
        logIf(3, Level.INFO, message, throwable) { "[DEBUG] $it" }

    // --- Configuration APIs ---
    /**
     * Set debug level for the caller's plugin context; falls back to default if no plugin context.
     * 为当前调用方所属的插件上下文设置调试级别；若无法确定插件上下文则回退到默认级别。
     */
    fun setDebugLevel(level: Int) {
        val ctx = resolveContext()
        ctx.plugin?.let { pluginLevels[it.name] = level } ?: run { defaultDebugLevel = level }
    }

    /**
     * Set debug level for a specific plugin.
     * 为指定插件设置调试级别。
     */
    fun setDebugLevel(plugin: JavaPlugin, level: Int) {
        pluginLevels[plugin.name] = level
    }

    /**
     * Set debug level for a specific package prefix (module).
     * 为指定包（模块）前缀设置调试级别。
     */
    fun setPackageDebugLevel(packagePrefix: String, level: Int) {
        packageLevels[packagePrefix] = level
    }
}
