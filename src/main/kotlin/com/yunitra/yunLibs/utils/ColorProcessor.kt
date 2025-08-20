package com.yunitra.yunLibs.utils

import kotlin.math.roundToInt

/**
 * Color text processor for Minecraft (Bukkit/Paper) using legacy section codes.
 * Minecraft（Bukkit/Paper）颜色文本处理器，使用传统 § 颜色码。
 *
 * Supports / 支持：
 * 1) Standard color/formatting codes: `&` or `§` + [0-9a-fk-or] (case-insensitive)
 *    标准颜色/格式代码：`&` 或 `§` + [0-9a-fk-or]（不区分大小写）
 * 2) HEX color: `<#RRGGBB>`
 *    HEX 颜色：`<#RRGGBB>`
 * 3) Gradient: `<gradient:#RRGGBB:#RRGGBB>text</gradient>` or `<g:#RRGGBB:#RRGGBB>text</g>`
 *    渐变：`<gradient:#RRGGBB:#RRGGBB>text</gradient>` 或 `<g:#RRGGBB:#RRGGBB>text</g>`
 * 4) Rainbow: `<rainbow>text</rainbow>` or `<r>text</r>`
 *    彩虹：`<rainbow>text</rainbow>` 或 `<r>text</r>`
 *
 * Extended options / 扩展选项：
 * - Multi-stop gradient: `<gradient:#c1:#c2:#c3>text</gradient>`
 *   多段渐变：`<gradient:#c1:#c2:#c3>text</gradient>`
 *
 * Gradient optional params / 渐变可选参数（在颜色列表后追加，以分号分隔）：
 * - ratios / ratio / r: `ratios=a,b,c`（数量应为 颜色数-1；不匹配时均分）
 * - speed / spd / d: `d=1.0`（默认 1.0）
 * - loop / l: `loop=true|false`（默认 false；true 表示 0..1 循环）
 * 示例：`<g:#00ffff:#ff0000:#0000ff; r=1,2,1; d=1.25; l=true>text</g>`
 *
 * Rainbow optional params / 彩虹可选参数（写在 <r ...> 的开标签上，以分号分隔）：
 * - saturation / sat / s: `s=1.0`（默认 1.0，范围 0..1）
 * - value / val / brightness / bright / b / v: `v=1.0`（默认 1.0，范围 0..1）
 * - speed / spd / d: `d=1.0`（默认 1.0）
 * - loop / l: `loop=false`（默认 false；true 表示 0..1 循环）
 * 示例：`<r; sat=0.8; value=0.9; d=2; l=1>text</r>`
 *
 * Conflict handling / 冲突处理：
 * - Duplicate keys are ignored after the first occurrence (first-wins).
 *   对同一类参数重复定义时，仅第一次生效，后续被忽略。
 *
 * Output is a String containing legacy section codes. For RGB, it emits the
 * 1.16+ format: `§x§R§R§G§G§B§B`.
 * 输出为包含传统 § 颜色码的字符串。对于 RGB，将输出 1.16+ 的格式：`§x§R§R§G§G§B§B`。
 */
object ColorProcessor {
    private val LEGACY_CODE_REGEX = Regex("(?i)([&§])([0-9A-FK-OR])")
    private val HEX_INLINE_REGEX = Regex("<#([0-9a-fA-F]{6})>")
    // gradient: <g:#hex[:#hex...][;ratios=...][;speed=...]>text</g>
    private val GRADIENT_BLOCK_REGEX = Regex("<(?:gradient|g):([^>]+)>(.*?)</(?:gradient|g)>", setOf(RegexOption.IGNORE_CASE))
    // rainbow: <r[;s=...;v=...;speed=...]>text</r>
    private val RAINBOW_BLOCK_REGEX = Regex("<(?:rainbow|r)(?:;[^>]*)?>(.*?)</(?:rainbow|r)>", setOf(RegexOption.IGNORE_CASE))

    /**
     * Process a string, converting supported color tokens to legacy section codes.
     * 处理字符串，将受支持的颜色标记转换为传统 § 颜色码。
     */
    fun process(input: String): String {
        var out = input

        // 1) Process gradient blocks (can be nested or multiple). Loop until stable.
        out = replaceUntilStable(out) { s ->
            s.replace(GRADIENT_BLOCK_REGEX) { m ->
                val spec = m.groupValues[1]
                val text = m.groupValues[2]
                val params = parseGradientSpec(spec)
                applyGradientMulti(text, params)
            }
        }

        // 2) Process rainbow blocks. Loop until stable in case of multiple blocks.
        out = replaceUntilStable(out) { s ->
            s.replace(RAINBOW_BLOCK_REGEX) { m ->
                // Extract full opening tag to parse params
                val full = m.value
                val openStart = full.indexOf('<')
                val openEnd = full.indexOf('>')
                val openTag = if (openStart >= 0 && openEnd > openStart) full.substring(openStart + 1, openEnd) else ""
                val opts = parseRainbowOpts(openTag)
                val text = m.groupValues[1]
                applyRainbow(text, opts)
            }
        }

        // 3) Inline HEX tokens
        out = out.replace(HEX_INLINE_REGEX) { m -> toSectionRgb(m.groupValues[1]) }

        // 4) Standard &/§ codes to section symbol
        out = out.replace(LEGACY_CODE_REGEX) { m ->
            val code = m.groupValues[2].lowercase()
            "§$code"
        }

        return out
    }

    // --- Helpers ---

    private fun replaceUntilStable(input: String, replacer: (String) -> String): String {
        var prev: String
        var cur = input
        do {
            prev = cur
            cur = replacer(cur)
        } while (cur != prev)
        return cur
    }

    private data class RGB(val r: Int, val g: Int, val b: Int)
    private data class GradientParams(val colors: List<RGB>, val ratios: List<Double>?, val speed: Double, val loop: Boolean)
    private data class RainbowOpts(val s: Double = 1.0, val v: Double = 1.0, val speed: Double = 1.0, val loop: Boolean = false)

    private fun hexToRgb(hex: String): RGB {
        val v = hex.trim().removePrefix("#")
        return RGB(v.substring(0, 2).toInt(16), v.substring(2, 4).toInt(16), v.substring(4, 6).toInt(16))
    }

    private fun toSectionRgb(hex: String): String {
        val v = hex.uppercase()
        return buildString(14) {
            append('§').append('x')
            append('§').append(v[0])
            append('§').append(v[1])
            append('§').append(v[2])
            append('§').append(v[3])
            append('§').append(v[4])
            append('§').append(v[5])
        }
    }

    private fun toSectionRgb(rgb: RGB): String = toSectionRgb("%02X%02X%02X".format(rgb.r.coerceIn(0, 255), rgb.g.coerceIn(0, 255), rgb.b.coerceIn(0, 255)))

    private fun lerp(a: Double, b: Double, t: Double): Double = a + (b - a) * t

    private fun lerp(rgbA: RGB, rgbB: RGB, t: Double): RGB {
        val r = lerp(rgbA.r.toDouble(), rgbB.r.toDouble(), t).roundToInt()
        val g = lerp(rgbA.g.toDouble(), rgbB.g.toDouble(), t).roundToInt()
        val b = lerp(rgbA.b.toDouble(), rgbB.b.toDouble(), t).roundToInt()
        return RGB(r, g, b)
    }

    /**
     * Apply a multi-stop gradient with optional ratios/speed across visible characters.
     * 应用于可见字符的多段渐变，支持可选的比例与速度参数。
     */
    private fun applyGradientMulti(text: String, params: GradientParams): String {
        if (text.isEmpty()) return text
        // Build piecewise segments [0..1] with cumulative weights
        val colors = params.colors
        if (colors.size == 1) return applySolid(text, colors.first())
        val ratios = if (params.ratios != null && params.ratios.size == colors.size - 1) {
            params.ratios
        } else {
            List(colors.size - 1) { 1.0 }
        }
        val total = ratios.sum().takeIf { it > 0 } ?: (colors.size - 1).toDouble()
        val segments = mutableListOf<Pair<Double, Double>>() // startT to endT for each segment; var acc = 0.0
        var acc = 0.0
        for (w in ratios) {
            val startT = acc / total
            acc += w
            val endT = acc / total
            segments += startT to endT
        }
        return colorizeVisible(text, params.speed, params.loop) { t ->
            var segIdx = 0
            while (segIdx < segments.size && t > segments[segIdx].second) segIdx++
            val (segStart, segEnd) = if (segIdx >= segments.size) segments.last() else segments[segIdx]
            val localT = if (segEnd > segStart) (t - segStart) / (segEnd - segStart) else 0.0
            val cA = colors[segIdx]
            val cB = colors[segIdx + 1]
            lerp(cA, cB, localT)
        }
    }

    private fun applySolid(text: String, color: RGB): String =
        colorizeVisible(text, speed = 1.0, loop = false) { _ -> color }

    /**
     * Apply a rainbow across visible characters in the text with options.
     * 对文本的可见字符应用彩虹渐变，支持可选参数。
     */
    private fun applyRainbow(text: String, opts: RainbowOpts): String =
        colorizeVisible(text, speed = opts.speed, loop = opts.loop) { t ->
            val hue = (t * 360.0 + 360.0) % 360.0
            hsvToRgb(h = hue, s = opts.s.coerceIn(0.0, 1.0), v = opts.v.coerceIn(0.0, 1.0))
        }

    private fun isControlStart(chars: CharArray, idx: Int): Boolean {
        if (idx < 0 || idx >= chars.size) return false
        val c = chars[idx]
        if (c != '&' && c != '§') return false
        return idx + 1 < chars.size && chars[idx + 1].code in CONTROL_CODE_CHARS
    }

    private val CONTROL_CODE_CHARS: Set<Int> = (('0'..'9') + ('a'..'f') + ('k'..'o') + 'r').flatMap { listOf(it.code, it.uppercaseChar().code) }.toSet()

    /**
     * Traverse the text, output each visible character with the color prefix of rgbAt(t);
     * t is the parameter based on the position of the visible character (0..1),
     * then transformed by speed/loop: scaled = baseT * speed; if loop=true, loop 0..1, otherwise truncate.
     * 遍历文本，将每个可见字符以 rgbAt(t) 的颜色前缀输出；t 为基于可见字符位置（0..1）的参数，
     * 再经 speed/loop 变换：scaled = baseT * speed；loop=true 时按 0..1 循环，否则截断。
     */
    private inline fun colorizeVisible(
        text: String,
        speed: Double,
        loop: Boolean,
        rgbAt: (t: Double) -> RGB
    ): String {
        if (text.isEmpty()) return text
        val chars = text.toCharArray()

        // 预扫描：统计可见字符数量
        var i = 0
        var visibleCount = 0
        while (i < chars.size) {
            if (isControlStart(chars, i)) { i += 2 } else { visibleCount++; i++ }
        }
        if (visibleCount == 0) return text
        val lastIdx = visibleCount - 1

        // 第二次遍历：按可见字符位置着色
        val sb = StringBuilder(text.length * 14)
        i = 0
        var vPos = 0
        while (i < chars.size) {
            if (isControlStart(chars, i)) {
                sb.append(chars[i])
                if (i + 1 < chars.size) sb.append(chars[i + 1])
                i += 2
                continue
            }
            val baseT = if (lastIdx == 0) 0.0 else vPos.toDouble() / lastIdx.toDouble()
            val scaled = baseT * speed
            val t = if (loop) ((scaled % 1.0) + 1.0) % 1.0 else scaled.coerceIn(0.0, 1.0)
            val rgb = rgbAt(t)
            sb.append(toSectionRgb(rgb)).append(chars[i])
            vPos++
            i++
        }
        return sb.toString()
    }

    // HSV [0..360, 0..1, 0..1]
    private fun hsvToRgb(h: Double, s: Double, v: Double): RGB {
        val hh = ((h % 360.0) + 360.0) % 360.0
        val c = v * s
        val x = c * (1 - kotlin.math.abs((hh / 60.0) % 2 - 1))
        val m = v - c
        val (r1, g1, b1) = when {
            hh < 60 -> Triple(c, x, 0.0)
            hh < 120 -> Triple(x, c, 0.0)
            hh < 180 -> Triple(0.0, c, x)
            hh < 240 -> Triple(0.0, x, c)
            hh < 300 -> Triple(x, 0.0, c)
            else -> Triple(c, 0.0, x)
        }
        val r = ((r1 + m) * 255).roundToInt()
        val g = ((g1 + m) * 255).roundToInt()
        val b = ((b1 + m) * 255).roundToInt()
        return RGB(r, g, b)
    }

    // --- Spec Parsing ---

    private fun parseGradientSpec(spec: String): GradientParams {
        // spec example: "#c1:#c2:#c3;ratios=1,2,1;speed=1.25"
        val parts = spec.split(';')
        val colorPart = parts.firstOrNull().orEmpty()
        val colorHexes = colorPart.split(':').filter { it.isNotBlank() }
        val colors = colorHexes.mapNotNull {
            val v = it.trim()
            if (v.startsWith("#") && v.length >= 7) runCatching { hexToRgb(v) }.getOrNull() else null
        }
        var ratios: List<Double>? = null
        var speed = 1.0
        var loop = false
        var ratiosSet = false
        var speedSet = false
        var loopSet = false
        for (i in 1 until parts.size) {
            val kv = parts[i].trim()
            val eq = kv.indexOf('=')
            if (eq <= 0) continue
            val key = kv.substring(0, eq).trim().lowercase()
            val value = kv.substring(eq + 1).trim()
            when (key) {
                in setOf("ratios", "ratio", "r") -> {
                    if (!ratiosSet) {
                        val nums = value.split(',').mapNotNull { runCatching { it.trim().toDouble() }.getOrNull() }
                        if (nums.isNotEmpty()) { ratios = nums; ratiosSet = true }
                    }
                }
                in setOf("speed", "spd", "d") -> {
                    if (!speedSet) { speed = runCatching { value.toDouble() }.getOrDefault(1.0); speedSet = true }
                }
                in setOf("loop", "l") -> {
                    if (!loopSet) { loop = parseBoolean(value); loopSet = true }
                }
            }
        }
        val safeColors = when (colors.size) {
            0 -> listOf(RGB(255, 255, 255), RGB(255, 255, 255))
            1 -> listOf(colors[0], colors[0])
            else -> colors
        }
        return GradientParams(safeColors, ratios, speed, loop)
    }

    private fun parseRainbowOpts(openTag: String): RainbowOpts {
        // openTag like: "rainbow;s=1.0;v=1.0;speed=1.0" or "r;speed=2"
        val parts = openTag.split(';')
        var s = 1.0
        var v = 1.0
        var speed = 1.0
        var loop = false
        var sSet = false
        var vSet = false
        var speedSet = false
        var loopSet = false
        for (i in 1 until parts.size) {
            val kv = parts[i]
            val eq = kv.indexOf('=')
            if (eq <= 0) continue
            val key = kv.substring(0, eq).trim().lowercase()
            val value = kv.substring(eq + 1).trim()
            when (key) {
                // saturation
                in setOf("s", "sat", "saturation") -> if (!sSet) { s = runCatching { value.toDouble() }.getOrDefault(1.0); sSet = true }
                // value/brightness
                in setOf("v", "val", "value", "b", "bright", "brightness") -> if (!vSet) { v = runCatching { value.toDouble() }.getOrDefault(1.0); vSet = true }
                // speed
                in setOf("speed", "spd", "d") -> if (!speedSet) { speed = runCatching { value.toDouble() }.getOrDefault(1.0); speedSet = true }
                // loop boolean
                in setOf("loop", "l") -> if (!loopSet) { loop = parseBoolean(value); loopSet = true }
            }
        }
        return RainbowOpts(s.coerceIn(0.0, 1.0), v.coerceIn(0.0, 1.0), speed, loop)
    }

    private fun parseBoolean(value: String): Boolean = when (value.trim().lowercase()) {
        "1", "true", "yes", "y", "on" -> true
        else -> false
    }

    // --- ANSI conversion for console logging ---
    /**
     * Convert legacy section codes (incl. RGB §x) to ANSI escape sequences for console.
     * 将传统 § 颜色码（含 RGB 的 §x 格式）转换为控制台 ANSI 转义序列。
     */
    fun toAnsi(input: String): String {
        val sb = StringBuilder(input.length * 2)
        var i = 0
        while (i < input.length) {
            val c = input[i]
            if (c == '§') {
                if (i + 1 < input.length) {
                    val n = input[i + 1]
                    if (n == 'x' || n == 'X') {
                        // §x§R§R§G§G§B§B
                        if (i + 13 < input.length) {
                            val hex = StringBuilder(6)
                            var j = i + 2
                            while (j <= i + 12) {
                                // expect '§' then char
                                if (input[j] == '§' && j + 1 < input.length) {
                                    hex.append(input[j + 1])
                                    j += 2
                                } else break
                            }
                            if (hex.length == 6) {
                                sb.append(rgbAnsi(hex.toString()))
                                i = i + 14
                                continue
                            }
                        }
                    } else {
                        // simple code
                        val ansi = simpleCodeToAnsi(n)
                        if (ansi != null) {
                            sb.append(ansi)
                            i += 2
                            continue
                        }
                    }
                }
            }
            sb.append(c)
            i++
        }
        // reset at end to avoid leaking styles
        sb.append("\u001B[0m")
        return sb.toString()
    }

    private fun rgbAnsi(hex: String): String {
        val r = hex.substring(0, 2).toInt(16)
        val g = hex.substring(2, 4).toInt(16)
        val b = hex.substring(4, 6).toInt(16)
        return "\u001B[38;2;${r};${g};${b}m"
    }

    private fun simpleCodeToAnsi(code: Char): String? {
        return when (code.lowercaseChar()) {
            // colors (approximate)
            '0' -> "\u001B[30m"
            '1' -> "\u001B[34m"
            '2' -> "\u001B[32m"
            '3' -> "\u001B[36m"
            '4' -> "\u001B[31m"
            '5' -> "\u001B[35m"
            '6' -> "\u001B[33m"
            '7' -> "\u001B[37m"
            '8' -> "\u001B[90m"
            '9' -> "\u001B[94m"
            'a' -> "\u001B[92m"
            'b' -> "\u001B[96m"
            'c' -> "\u001B[91m"
            'd' -> "\u001B[95m"
            'e' -> "\u001B[93m"
            'f' -> "\u001B[97m"
            // formatting
            'l' -> "\u001B[1m"   // bold
            'n' -> "\u001B[4m"   // underline
            'o' -> "\u001B[3m"   // italic
            'm' -> "\u001B[9m"   // strikethrough
            'k' -> null          // obfuscated not supported in ANSI
            'r' -> "\u001B[0m"   // reset
            else -> null
        }
    }

    /**
     * Strip all legacy section codes (incl. §x RGB) leaving plain text.
     * 去除所有传统 § 颜色码（包括 §x RGB），仅保留纯文本。
     */
    fun strip(input: String): String {
        val sb = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val c = input[i]
            if (c == '§') {
                if (i + 1 < input.length) {
                    val n = input[i + 1]
                    if (n == 'x' || n == 'X') {
                        // Try to skip §x§R§R§G§G§B§B
                        if (i + 13 < input.length) {
                            var j = i + 2
                            var ok = true
                            while (j <= i + 12) {
                                if (input[j] == '§' && j + 1 < input.length) {
                                    j += 2
                                } else { ok = false; break }
                            }
                            if (ok) { i += 14; continue }
                        }
                        // Fallback: skip §x only
                        i += 2
                        continue
                    } else {
                        // Skip simple code §.
                        i += 2
                        continue
                    }
                }
                // Lone §
                i++
                continue
            }
            sb.append(c)
            i++
        }
        return sb.toString()
    }
}
